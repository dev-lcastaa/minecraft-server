import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import javax.tools.ToolProvider;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.*;

public class CoremodTest {
    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0]);
        Path work = source.resolve(".test-work-" + UUID.randomUUID());
        Files.createDirectory(work);
        try {
            Map<String, String> stubs = Map.ofEntries(
                Map.entry("net.minecraft.tags.TagKey", "public class TagKey {}"),
                Map.entry("net.minecraft.tags.ItemTags",
                    "public class ItemTags { public static TagKey create(net.minecraft.resources.ResourceLocation id) { return new TagKey(); }}"),
                Map.entry("net.minecraft.world.entity.LivingEntity",
                    "public class LivingEntity { public final net.minecraft.world.item.ItemStack hand; public LivingEntity(boolean flesh) { hand=new net.minecraft.world.item.ItemStack(new net.minecraft.world.item.Item(flesh ? \"flesh\" : \"bone\")); } public net.minecraft.world.item.ItemStack m_21205_() { return hand; }}"),
                Map.entry(
                "net.minecraftforge.coremod.api.ASMAPI",
                "public class ASMAPI { public static String mapMethod(String name) { return name; }}"),
                Map.entry(
                "net.minecraft.resources.ResourceLocation",
                "public class ResourceLocation { public final String id; public ResourceLocation(String id) { this.id=id; }}"),
                Map.entry("net.minecraft.world.level.ItemLike", "public interface ItemLike {}"),
                Map.entry(
                "net.minecraft.world.item.Item",
                "public class Item implements net.minecraft.world.level.ItemLike { public final String id; public Item(String id) { this.id=id; }}"),
                Map.entry(
                "net.minecraft.world.item.ItemStack",
                "public class ItemStack { public final net.minecraft.world.level.ItemLike item; public ItemStack(net.minecraft.world.level.ItemLike item) { this.item=item; } public boolean m_204117_(net.minecraft.tags.TagKey tag) { return ((Item)item).id.equals(\"flesh\"); }}"),
                Map.entry(
                "net.minecraftforge.registries.IForgeRegistry",
                "public interface IForgeRegistry { Object getValue(net.minecraft.resources.ResourceLocation id); }"),
                Map.entry(
                "net.minecraftforge.registries.ForgeRegistries",
                "public class ForgeRegistries { public static final IForgeRegistry ITEMS = id -> new net.minecraft.world.item.Item(id.id); }")
            );
            List<String> compilerArgs = new ArrayList<>(List.of("-source", "17", "-target", "17", "-Xlint:-options"));
            for (var entry : stubs.entrySet()) {
                Path file = work.resolve(entry.getKey().replace('.', '/') + ".java");
                Files.createDirectories(file.getParent());
                Files.writeString(file, "package " + entry.getKey().substring(0, entry.getKey().lastIndexOf('.')) +
                    "; " + entry.getValue());
                compilerArgs.add(file.toString());
            }
            if (ToolProvider.getSystemJavaCompiler().run(null, null, null, compilerArgs.toArray(String[]::new)) != 0) {
                throw new AssertionError("Fixture compiler failed");
            }
            try (var loader = new URLClassLoader(new java.net.URL[]{work.toUri().toURL()}, CoremodTest.class.getClassLoader())) {
                var engine = new NashornScriptEngineFactory().getScriptEngine(new String[0], loader);
                engine.eval(Files.readString(source.resolve("coremods/mob_loot_compat.js")));
                ScriptObjectMirror transforms = (ScriptObjectMirror) engine.eval("initializeCoreMod()");
                ClassNode hurt = read(Path.of(args[1]).resolve("sons_of_sins-2.2.1-forge-1.20.1.jar"),
                    "net/mcreator/sonsofsins/procedures/DamagesHurtProcedure");
                ScriptObjectMirror blood = (ScriptObjectMirror) transforms.get("blood_on_kill_only");
                MethodNode method = target(hurt, blood);
                ((ScriptObjectMirror) blood.get("transformer")).call(null, method);
                Frame<BasicValue>[] frames = new Analyzer<>(new BasicVerifier()).analyze(hurt.name, method);
                int bottles = 0, reachableBottles = 0, preservedSlicing = 0;
                for (int i = 0; i < method.instructions.size(); i++) {
                    AbstractInsnNode insn = method.instructions.get(i);
                    if (insn instanceof FieldInsnNode field && field.name.equals("BOTTLE_OF_BLOOD")) {
                        bottles++;
                        if (frames[i] != null) reachableBottles++;
                    }
                    if (insn instanceof LdcInsnNode ldc && ldc.cst.equals("sons_of_sins:is_slicer") && frames[i] != null) {
                        preservedSlicing++;
                    }
                }
                if (bottles != 1 || reachableBottles != 0 || preservedSlicing != 1) {
                    throw new AssertionError("Native blood must be unreachable; combat/slicing must remain reachable");
                }
                ClassNode death = read(Path.of(args[1]).resolve("sons_of_sins-2.2.1-forge-1.20.1.jar"),
                    "net/mcreator/sonsofsins/procedures/WhenEntityDieProcedure");
                for (MethodNode nativeDeath : death.methods) {
                    for (AbstractInsnNode insn : nativeDeath.instructions) {
                        if (insn instanceof FieldInsnNode field && field.name.equals("BOTTLE_OF_BLOOD")) {
                            throw new AssertionError("Unexpected native death blood path would double sickle extraction");
                        }
                    }
                }
                verifyAsh(loader, transforms, death, work);
                ClassNode arrow = read(Path.of(args[1]).resolve("supplementaries-1.20-3.1.44-forge.jar"),
                    "net/mehvahdjukaar/supplementaries/common/items/loot/RandomArrowFunction");
                ScriptObjectMirror arrows = (ScriptObjectMirror) transforms.get("obtainable_quiver_arrows");
                MethodNode setup = target(arrow, arrows);
                ((ScriptObjectMirror) arrows.get("transformer")).call(null, setup);
                new Analyzer<>(new BasicVerifier()).analyze(arrow.name, setup);
                ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
                writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, arrow.name, null, "java/lang/Object", null);
                writer.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "RANDOM_ARROWS", "Ljava/util/List;", null, null).visitEnd();
                setup.accept(writer);
                MethodVisitor init = writer.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                init.visitCode();
                init.visitTypeInsn(Opcodes.NEW, "java/util/ArrayList");
                init.visitInsn(Opcodes.DUP);
                init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/util/ArrayList", "<init>", "()V", false);
                init.visitFieldInsn(Opcodes.PUTSTATIC, arrow.name, "RANDOM_ARROWS", "Ljava/util/List;");
                init.visitInsn(Opcodes.RETURN);
                init.visitMaxs(0, 0);
                init.visitEnd();
                writer.visitEnd();
                Path fixture = work.resolve(arrow.name + ".class");
                Files.createDirectories(fixture.getParent());
                Files.write(fixture, writer.toByteArray());
                Class<?> actual = loader.loadClass(arrow.name.replace('/', '.'));
                for (int i = 0; i < 2; i++) {
                    actual.getMethod("setup").invoke(null);
                    List<?> list = (List<?>) actual.getField("RANDOM_ARROWS").get(null);
                    if (list.size() != 1) throw new AssertionError("Arrow pool must contain exactly one obtainable item");
                    Object item = list.get(0).getClass().getField("item").get(list.get(0));
                    if (!item.getClass().getField("id").get(item).equals("minecraft:arrow")) {
                        throw new AssertionError("Random quiver arrow must be obtainable");
                    }
                }
            }
            System.out.println("Installed mob loot bytecode verification and arrow execution passed");
        } finally {
            try (var paths = Files.walk(work)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    static void verifyAsh(URLClassLoader loader, ScriptObjectMirror transforms, ClassNode death, Path work) throws Exception {
        var patch = (ScriptObjectMirror) transforms.get("rare_weapon_ash");
        MethodNode method = target(death, patch);
        int nativeAshFields = 0;
        for (var insn : method.instructions) {
            if (insn instanceof FieldInsnNode field && field.name.equals("ETHER_ASHES")) nativeAshFields++;
        }
        if (nativeAshFields != 1) throw new AssertionError("Only one native osseous/flesh death ash source is supported");
        ((ScriptObjectMirror) patch.get("transformer")).call(null, method);
        new Analyzer<>(new BasicVerifier()).analyze(death.name, method);
        AbstractInsnNode first = null, last = null;
        for (var insn : method.instructions) {
            if (insn instanceof LdcInsnNode ldc && ldc.cst.equals("mob_loot_compat:flesh_ash_weapons")) {
                first = insn;
                for (int i = 0; i < 5; i++) first = first.getPrevious();
            }
            if (first != null && insn instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFLE) {
                last = insn; break;
            }
        }
        if (first == null || last == null || !(first instanceof VarInsnNode v) || v.var != 3)
            throw new AssertionError("Ash gate must use the native killer, not victim or weapon-independent sources");
        MethodNode roll = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "roll", "(Ljava/lang/Object;D)Z", null, null);
        var labels = new HashMap<LabelNode, LabelNode>();
        for (var insn : method.instructions) if (insn instanceof LabelNode label) labels.put(label, new LabelNode());
        LabelNode failure = labels.get(((JumpInsnNode)last).label);
        for (var insn = first; insn != last.getNext(); insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call && call.owner.equals("java/lang/Math") && call.name.equals("random")) {
                roll.instructions.add(new VarInsnNode(Opcodes.DLOAD, 1));
            } else {
                var copy = insn.clone(labels);
                if (copy instanceof VarInsnNode var && var.var == 3) var.var = 0;
                roll.instructions.add(copy);
            }
        }
        roll.instructions.add(new InsnNode(Opcodes.ICONST_1));
        roll.instructions.add(new InsnNode(Opcodes.IRETURN));
        roll.instructions.add(failure);
        roll.instructions.add(new InsnNode(Opcodes.ICONST_0));
        roll.instructions.add(new InsnNode(Opcodes.IRETURN));
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "test/AshGate", null, "java/lang/Object", null);
        roll.accept(writer); writer.visitEnd();
        Path file = work.resolve("test/AshGate.class");
        Files.createDirectories(file.getParent()); Files.write(file, writer.toByteArray());
        var invoke = loader.loadClass("test.AshGate").getMethod("roll", Object.class, double.class);
        var entity = loader.loadClass("net.minecraft.world.entity.LivingEntity").getConstructor(boolean.class);
        for (boolean flesh : new boolean[]{false, true}) {
            Object killer = entity.newInstance(flesh);
            double chance = flesh ? 0.15 : 0.05;
            for (double value : new double[]{0, Math.nextDown(chance), chance, Math.nextUp(chance), 0.999999}) {
                if ((boolean)invoke.invoke(null, killer, value) != (value < chance)) throw new AssertionError("Ash boundary " + value);
            }
            int successes = 0;
            for (int i = 0; i < 10000; i++) if ((boolean)invoke.invoke(null, killer, (i + 0.5)/10000)) successes++;
            if (successes != (flesh ? 1500 : 500)) throw new AssertionError("Measured ash probability " + successes);
        }
        int caps = 0;
        for (var insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals("net/minecraft/world/item/ItemStack") && call.name.equals("m_41764_")) {
                if (insn.getPrevious().getOpcode() != Opcodes.ICONST_1 ||
                    insn.getPrevious().getPrevious().getOpcode() != Opcodes.POP) throw new AssertionError("Ash count not capped");
                caps++;
            }
        }
        if (caps != 1) throw new AssertionError("Only weapon ash quantity may change");
        System.out.println("Measured weapon ash: osseous/sinful 5%, flesh 15%, maximum one; native method verified");
    }

    static ClassNode read(Path jar, String name) throws Exception {
        try (JarFile zip = new JarFile(jar.toFile())) {
            ClassNode node = new ClassNode();
            new ClassReader(zip.getInputStream(zip.getJarEntry(name + ".class")).readAllBytes()).accept(node, 0);
            return node;
        }
    }

    static MethodNode target(ClassNode node, ScriptObjectMirror transform) {
        ScriptObjectMirror target = (ScriptObjectMirror) transform.get("target");
        return node.methods.stream().filter(m -> m.name.equals(target.get("methodName")) &&
            m.desc.equals(target.get("methodDesc"))).findFirst().orElseThrow();
    }
}
