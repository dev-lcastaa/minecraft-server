import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import javax.tools.ToolProvider;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.*;

class ButcherDropsTest {
    static final String PROCEDURES = "net/mcreator/butchersdelight/procedures/";
    static final String BLOCKS = "net/mcreator/butchersdelight/init/ButchersdelightModBlocks";
    static final String DROPS = "net/serverfixes/inventory/ButcherDrops";
    static Path root, work;

    public static void main(String[] args) throws Exception {
        root = Path.of(args[0]);
        work = root.resolve("tools/inventory-carcass-compat/.drops-test-" + UUID.randomUUID());
        Files.createDirectory(work);
        try {
            compileFixtures();
            try (var loader = new URLClassLoader(new java.net.URL[]{work.toUri().toURL()}, ButcherDropsTest.class.getClassLoader())) {
                var engine = new NashornScriptEngineFactory().getScriptEngine(new String[]{"--language=es6"}, loader);
                engine.eval(Files.readString(root.resolve("tools/inventory-carcass-compat/coremods/inventory_carcass.js")));
                var patches = (ScriptObjectMirror)engine.eval("initializeCoreMod()");
                verifyRack(patches);
                verifyHoglin(patches);
                verifyHelper(loader);
            }
            if (args.length > 1) verifyMinecraftLinks(Path.of(args[1]));
            System.out.println("Cold Sweat goat fur and hoglin hide butchery drops passed");
        } finally {
            try (var paths = Files.walk(work)) {
                for (var p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }

    static void verifyRack(ScriptObjectMirror patches) throws Exception {
        ClassNode rack = read(root.resolve("mods/Butchersdelight beta 1.20.1 2.1.0.jar"), PROCEDURES + "ProRackProcedure");
        MethodNode execute = transform(patches, "rack_goat_fur", rack);
        var drops = drops(execute, "cold_sweat:goat_fur");
        if (drops.size() != 1 || drops(execute, "cold_sweat:hoglin_hide").size() != 0)
            throw new AssertionError("Goat rack must gain exactly one goat fur drop");
        AbstractInsnNode drop = drops.get(0);
        if (offset(drop) != Opcodes.DADD) throw new AssertionError("Goat fur must use the rack's native y+1 drop position");
        int spawns = 0;
        boolean goat = false;
        for (var node = drop.getPrevious(); node != null; node = node.getPrevious()) {
            if (node instanceof MethodInsnNode m && m.name.equals("m_7967_") && !goat) spawns++;
            if (isBlock(node, "RACKHOGLIN") || isBlock(node, "RACKSHEEP") || isBlock(node, "RACKCOW")) break;
            if (isBlock(node, "RACKGOAT")) goat = true;
        }
        if (!goat || spawns != 5) throw new AssertionError("Goat fur must follow the five native goat completion drops: " + spawns);
        boolean damaged = false;
        for (var node = drop.getNext(); node != null && !isBlock(node, "RACKHOGLIN"); node = node.getNext()) {
            if (node instanceof MethodInsnNode m && m.name.equals("m_7967_")) throw new AssertionError("Goat fur must be the final drop");
            if (node instanceof MethodInsnNode m && m.name.equals("m_220157_")) damaged = true;
        }
        if (!damaged) throw new AssertionError("Goat fur must precede the native shear damage");
    }

    static void verifyHoglin(ScriptObjectMirror patches) throws Exception {
        ClassNode hoglin = read(root.resolve("mods/Butchersdelight beta 1.20.1 2.1.0.jar"), PROCEDURES + "ProhookedhoglinProcedure");
        MethodNode execute = transform(patches, "hoglin_hide", hoglin);
        var drops = drops(execute, "cold_sweat:hoglin_hide");
        if (drops.size() != 2) throw new AssertionError("Hoglin butchering must gain exactly two completion hide drops");
        var stages = new ArrayList<String>();
        for (var drop : drops) {
            if (offset(drop) != Opcodes.DSUB) throw new AssertionError("Hoglin hide must use the native hide drop position");
            var next = drop.getNext();
            if (!(next instanceof MethodInsnNode m && m.owner.equals("net/minecraftforge/fml/ModList")) ||
                !(next.getNext() instanceof LdcInsnNode l && "nethersdelight".equals(l.cst)))
                throw new AssertionError("Hoglin hide must join the native hide branch");
            for (var node = drop.getPrevious(); node != null; node = node.getPrevious()) {
                if (node instanceof FieldInsnNode f && f.owner.equals(BLOCKS) && f.getOpcode() == Opcodes.GETSTATIC &&
                    (f.name.equals("DEADHOGLINBLOCK") || f.name.equals("HOOKEDHOGLINP_3"))) {
                    stages.add(f.name);
                    break;
                }
            }
        }
        if (!stages.equals(List.of("DEADHOGLINBLOCK", "HOOKEDHOGLINP_3")))
            throw new AssertionError("Hoglin hide must drop at dead block and final hooked completion: " + stages);
    }

    static MethodNode transform(ScriptObjectMirror patches, String name, ClassNode node) throws Exception {
        MethodNode execute = node.methods.stream()
            .filter(m -> m.name.equals("execute") && m.desc.startsWith("(Lnet/minecraftforge/eventbus/api/Event;"))
            .findFirst().orElseThrow();
        var patch = (ScriptObjectMirror)patches.get(name);
        var target = (ScriptObjectMirror)patch.get("target");
        if (!target.get("methodName").equals("execute") || !target.get("methodDesc").equals(execute.desc))
            throw new AssertionError("Coremod target must match the installed procedure");
        ((ScriptObjectMirror)patch.get("transformer")).call(null, execute);
        new Analyzer<>(new BasicVerifier()).analyze(node.name, execute);
        boolean rejected = false;
        try {
            ((ScriptObjectMirror)patch.get("transformer")).call(null, execute);
        } catch (RuntimeException expected) {
            rejected = expected.getMessage().contains("already patched");
        }
        if (!rejected) throw new AssertionError("Re-applying must fail fast instead of duplicating drops");
        return execute;
    }

    static List<AbstractInsnNode> drops(MethodNode method, String id) {
        var calls = new ArrayList<AbstractInsnNode>();
        for (var node : method.instructions) {
            if (node instanceof MethodInsnNode m && m.owner.equals(DROPS) && m.name.equals("drop") &&
                m.getPrevious() instanceof LdcInsnNode l && id.equals(l.cst)) calls.add(node);
        }
        return calls;
    }

    static int offset(AbstractInsnNode drop) {
        return drop.getPrevious().getPrevious().getPrevious().getOpcode();
    }

    static boolean isBlock(AbstractInsnNode node, String name) {
        return node instanceof FieldInsnNode f && f.getOpcode() == Opcodes.GETSTATIC && f.owner.equals(BLOCKS) && f.name.equals(name);
    }

    static void verifyHelper(ClassLoader loader) throws Exception {
        Class<?> drops = loader.loadClass(DROPS.replace('/', '.'));
        Class<?> accessor = loader.loadClass("net.minecraft.world.level.LevelAccessor");
        var drop = drops.getMethod("drop", accessor, double.class, double.class, double.class, String.class);
        Class<?> server = loader.loadClass("net.minecraft.server.level.ServerLevel");
        Object level = server.getConstructor().newInstance();
        drop.invoke(null, level, 1.0, 2.0, 3.0, "cold_sweat:goat_fur");
        var spawned = (List<?>)server.getField("spawned").get(level);
        if (spawned.size() != 1 || !spawned.get(0).toString().equals("cold_sweat:goat_fur@1.0,2.0,3.0 delay=10"))
            throw new AssertionError("Server drop must spawn one item with native pickup delay: " + spawned);
        drop.invoke(null, loader.loadClass("net.minecraft.world.level.Level").getConstructor().newInstance(),
            1.0, 2.0, 3.0, "cold_sweat:goat_fur");
        try {
            drop.invoke(null, level, 1.0, 2.0, 3.0, "cold_sweat:missing");
            throw new AssertionError("Missing Cold Sweat items must fail fast");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            if (!(expected.getCause() instanceof IllegalStateException)) throw expected;
        }
        if (spawned.size() != 1) throw new AssertionError("Client levels and missing items must not spawn drops");
    }

    static void verifyMinecraftLinks(Path minecraft) throws Exception {
        var required = Map.of(
            "net/minecraft/world/entity/item/ItemEntity", List.of(
                "<init>(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V", "m_32010_(I)V"),
            "net/minecraft/server/level/ServerLevel", List.of("m_7967_(Lnet/minecraft/world/entity/Entity;)Z"),
            "net/minecraft/world/item/ItemStack", List.of("<init>(Lnet/minecraft/world/level/ItemLike;)V"),
            "net/minecraft/resources/ResourceLocation", List.of("<init>(Ljava/lang/String;)V"));
        for (var entry : required.entrySet()) {
            var node = read(minecraft, entry.getKey());
            for (String member : entry.getValue()) {
                if (node.methods.stream().noneMatch(m -> (m.name + m.desc).equals(member)))
                    throw new AssertionError("Missing Minecraft member " + entry.getKey() + "." + member);
            }
        }
        var item = read(minecraft, "net/minecraft/world/item/Item");
        if (!item.interfaces.contains("net/minecraft/world/level/ItemLike")) throw new AssertionError("Item must be ItemLike");
    }

    static void compileFixtures() throws Exception {
        var stubs = new LinkedHashMap<String, String>();
        stubs.put("net.minecraftforge.coremod.api.ASMAPI",
            "public class ASMAPI { public static String mapMethod(String s){return s;} public static String mapField(String s){return s;} }");
        stubs.put("net.minecraft.world.level.LevelAccessor", "public interface LevelAccessor {}");
        stubs.put("net.minecraft.world.level.Level", "public class Level implements LevelAccessor {}");
        stubs.put("net.minecraft.world.entity.Entity", "public class Entity {}");
        stubs.put("net.minecraft.server.level.ServerLevel", """
            public class ServerLevel extends net.minecraft.world.level.Level {
                public final java.util.List<Object> spawned = new java.util.ArrayList<>();
                public boolean m_7967_(net.minecraft.world.entity.Entity entity) { return spawned.add(entity); }
            }""");
        stubs.put("net.minecraft.world.level.ItemLike", "public interface ItemLike {}");
        stubs.put("net.minecraft.world.item.Item", """
            public class Item implements net.minecraft.world.level.ItemLike {
                public final String id; public Item(String id) { this.id = id; }
            }""");
        stubs.put("net.minecraft.world.item.ItemStack", """
            public class ItemStack {
                public final String id;
                public ItemStack(net.minecraft.world.level.ItemLike item) { id = ((Item)item).id; }
            }""");
        stubs.put("net.minecraft.world.entity.item.ItemEntity", """
            public class ItemEntity extends net.minecraft.world.entity.Entity {
                final String text; int delay;
                public ItemEntity(net.minecraft.world.level.Level level, double x, double y, double z,
                        net.minecraft.world.item.ItemStack stack) { text = stack.id + "@" + x + "," + y + "," + z; }
                public void m_32010_(int delay) { this.delay = delay; }
                public String toString() { return text + " delay=" + delay; }
            }""");
        stubs.put("net.minecraft.resources.ResourceLocation", """
            public class ResourceLocation { public final String id; public ResourceLocation(String id) { this.id = id; } }""");
        stubs.put("net.minecraftforge.registries.IForgeRegistry", """
            public interface IForgeRegistry {
                boolean containsKey(net.minecraft.resources.ResourceLocation key);
                Object getValue(net.minecraft.resources.ResourceLocation key);
            }""");
        stubs.put("net.minecraftforge.registries.ForgeRegistries", """
            public class ForgeRegistries {
                public static final IForgeRegistry ITEMS = new IForgeRegistry() {
                    public boolean containsKey(net.minecraft.resources.ResourceLocation key) {
                        return key.id.equals("cold_sweat:goat_fur") || key.id.equals("cold_sweat:hoglin_hide");
                    }
                    public Object getValue(net.minecraft.resources.ResourceLocation key) {
                        return new net.minecraft.world.item.Item(key.id);
                    }
                };
            }""");
        var compiler = new ArrayList<String>(List.of("-source", "17", "-target", "17", "-Xlint:-options", "-d", work.toString()));
        for (var entry : stubs.entrySet()) {
            Path file = work.resolve(entry.getKey().replace('.', '/') + ".java");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "package " + entry.getKey().substring(0, entry.getKey().lastIndexOf('.')) + ";\n" + entry.getValue());
            compiler.add(file.toString());
        }
        compiler.add(root.resolve("tools/inventory-carcass-compat/src/net/serverfixes/inventory/ButcherDrops.java").toString());
        if (ToolProvider.getSystemJavaCompiler().run(null, null, null, compiler.toArray(String[]::new)) != 0)
            throw new AssertionError("Fixture compilation failed");
    }

    static ClassNode read(Path jar, String name) throws Exception {
        try (var zip = new JarFile(jar.toFile())) {
            ClassNode node = new ClassNode();
            new ClassReader(zip.getInputStream(zip.getJarEntry(name + ".class")).readAllBytes()).accept(node, 0);
            return node;
        }
    }
}
