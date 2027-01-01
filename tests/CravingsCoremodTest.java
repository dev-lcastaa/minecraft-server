import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.jar.JarFile;
import javax.tools.ToolProvider;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import java.util.Set;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import org.openjdk.nashorn.api.scripting.ScriptObjectMirror;

class CravingsCoremodTest {
    // Mirrors CoreModEngine's sandbox in Forge coremods 5.2.4.
    private static final Set<String> ALLOWED_CLASSES = Set.of(
        "net.minecraftforge.coremod.api.ASMAPI", "org.objectweb.asm.Attribute", "org.objectweb.asm.Handle",
        "org.objectweb.asm.Label", "org.objectweb.asm.Opcodes", "org.objectweb.asm.Type",
        "org.objectweb.asm.TypePath", "org.objectweb.asm.TypeReference",
        "org.objectweb.asm.tree.AbstractInsnNode", "org.objectweb.asm.tree.FieldInsnNode",
        "org.objectweb.asm.tree.FieldNode", "org.objectweb.asm.tree.FrameNode",
        "org.objectweb.asm.tree.IincInsnNode", "org.objectweb.asm.tree.InsnList",
        "org.objectweb.asm.tree.InsnNode", "org.objectweb.asm.tree.IntInsnNode",
        "org.objectweb.asm.tree.InvokeDynamicInsnNode", "org.objectweb.asm.tree.JumpInsnNode",
        "org.objectweb.asm.tree.LabelNode", "org.objectweb.asm.tree.LdcInsnNode",
        "org.objectweb.asm.tree.LineNumberNode", "org.objectweb.asm.tree.LocalVariableAnnotationNode",
        "org.objectweb.asm.tree.LocalVariableNode", "org.objectweb.asm.tree.LookupSwitchInsnNode",
        "org.objectweb.asm.tree.MethodInsnNode", "org.objectweb.asm.tree.MethodNode",
        "org.objectweb.asm.tree.MultiANewArrayInsnNode", "org.objectweb.asm.tree.ParameterNode",
        "org.objectweb.asm.tree.TableSwitchInsnNode", "org.objectweb.asm.tree.TryCatchBlockNode",
        "org.objectweb.asm.tree.TypeAnnotationNode", "org.objectweb.asm.tree.TypeInsnNode",
        "org.objectweb.asm.tree.VarInsnNode");
    private static final Set<String> ALLOWED_PACKAGES = Set.of(
        "java.util", "java.util.function", "org.objectweb.asm.util");

    private static boolean allowed(String name) {
        int dot = name.lastIndexOf('.');
        return ALLOWED_CLASSES.contains(name) || (dot > 0 && ALLOWED_PACKAGES.contains(name.substring(0, dot)));
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory(Path.of(args[1]).getParent(), ".cravings-bytecode-test-");
        try {
            fixtures(directory);
            try (var loader = new URLClassLoader(new java.net.URL[]{directory.toUri().toURL()},
                    CravingsCoremodTest.class.getClassLoader())) {
                var engine = new NashornScriptEngineFactory().getScriptEngine(
                    new String[]{"--language=es6"}, loader, CravingsCoremodTest::allowed);
                engine.eval(Files.readString(Path.of(args[0])));
                var transforms = (ScriptObjectMirror)engine.eval("var transforms = initializeCoreMod(); transforms");
                ClassNode helpers = null;
                int durationCalls = 0;
                int xpCalls = 0;
                int levelCalls = 0;
                int placedCalls = 0;
                for (String key : transforms.keySet()) {
                    var transform = (ScriptObjectMirror)transforms.get(key);
                    var target = (ScriptObjectMirror)transform.get("target");
                    boolean isClass = target.get("type").equals("CLASS");
                    String name = (String)target.get(isClass ? "name" : "class");
                    ClassNode node = readClass(Path.of(args[1]), directory, name);
                    engine.put("testKey", key);
                    if (isClass) {
                        engine.put("testNode", node);
                        engine.eval("transforms[testKey].transformer(testNode)");
                    } else {
                        var matches = node.methods.stream().filter(method ->
                            method.name.equals(target.get("methodName")) &&
                            method.desc.equals(target.get("methodDesc"))).toList();
                        if (matches.size() != 1) throw new AssertionError("Method target changed: " + name);
                        engine.put("testMethod", matches.get(0));
                        engine.eval("transforms[testKey].transformer(testMethod)");
                    }
                    for (MethodNode method : node.methods) {
                        if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
                        method.maxStack += 16;
                        try {
                            new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
                        } catch (Exception e) {
                            throw new AssertionError("Invalid transformed method " + node.name + "." + method.name, e);
                        }
                        for (var instruction : method.instructions) {
                            if (instruction instanceof MethodInsnNode call) {
                                if (call.name.equals("serverfixes$scaleDuration")) {
                                    var load = call.getPrevious();
                                    if (!(load instanceof org.objectweb.asm.tree.VarInsnNode local) || local.var != 7) {
                                        throw new AssertionError("Reward must use the consuming player");
                                    }
                                    if (!(load.getPrevious() instanceof org.objectweb.asm.tree.FieldInsnNode field) ||
                                            field.name.startsWith("bonus_") ||
                                            !(field.name.endsWith("_duration") || field.name.endsWith("_xp_amount"))) {
                                        throw new AssertionError("Only the base reward duration and XP may be scaled");
                                    }
                                    if (field.name.endsWith("_xp_amount")) xpCalls++;
                                    else durationCalls++;
                                }
                                if (call.name.equals("serverfixes$boostEffectLevel")) {
                                    var load = call.getPrevious();
                                    if (!(load instanceof org.objectweb.asm.tree.VarInsnNode local) || local.var != 7 ||
                                            !(load.getPrevious() instanceof org.objectweb.asm.tree.FieldInsnNode field) ||
                                            !field.name.endsWith("_level")) {
                                        throw new AssertionError("Effect level boost must use the consumed item's tier");
                                    }
                                    levelCalls++;
                                }
                                if (call.name.equals("onItemUseFinish")) placedCalls++;
                            }
                        }
                    }
                    if (name.endsWith(".EatingCheckProcedure")) helpers = node;
                }
                if (durationCalls != 15 || xpCalls != 16 || levelCalls != 10 || placedCalls != 5) {
                    throw new AssertionError("Expected 15 duration, 16 XP, 10 effect-level and 5 placed-food paths, got " +
                        durationCalls + "/" + xpCalls + "/" + levelCalls + "/" + placedCalls);
                }
                if (!transforms.containsKey("RawXP")) throw new AssertionError("Raw XP scaling hook is missing");
                if (helpers == null) throw new AssertionError("Food helpers missing");
                saveHelpers(directory, helpers);
                Class<?> helperClass = loader.loadClass("net.dyrohc.cravings.procedures.EatingCheckProcedure");
                Class<?> entity = loader.loadClass("net.minecraft.world.entity.Entity");
                var scale = helperClass.getMethod("serverfixes$scaleDuration", double.class, entity);
                var constructor = entity.getConstructor(String.class);
                for (String id : new String[]{"tier_1", "tier_2", "tier_3", "tier_4", "unlisted"}) {
                    double multiplier = switch (id) {
                        case "tier_2" -> 1;
                        case "tier_3" -> 2;
                        case "tier_4" -> 3;
                        default -> 0.5;
                    };
                    for (double base : new double[]{0, 3, 8, 6000, 1200}) {
                        double actual = (double)scale.invoke(null, base, constructor.newInstance(id));
                        if (actual != base * multiplier) throw new AssertionError(id + ": " + actual);
                    }
                }
                var boost = helperClass.getMethod("serverfixes$boostEffectLevel", double.class, entity);
                if (!boost.invoke(null, 0.0, constructor.newInstance("tier_4")).equals(1.0) ||
                        !boost.invoke(null, 0.0, constructor.newInstance("tier_3")).equals(0.0)) {
                    throw new AssertionError("Only T4 foods should increase effect level");
                }
                Class<?> item = loader.loadClass("net.minecraft.world.item.Item");
                var food = helperClass.getMethod("serverfixes$isFood", item);
                var itemConstructor = item.getConstructor(String.class, boolean.class);
                for (var test : new Object[][]{
                    {"ordinary_food", true, true}, {"placed", false, true},
                    {"drink", false, true}, {"stone", false, false}, {"raw_ingredient", true, false},
                    {"raw_meat", true, true}
                }) {
                    if (!food.invoke(null, itemConstructor.newInstance(test[0], test[1])).equals(test[2])) {
                        throw new AssertionError("Food gate: " + test[0]);
                    }
                }
                System.out.println("Cravings installed-bytecode and reward tests passed: 15 duration, 16 XP, " +
                    "10 effect-level paths, 5 placed-food paths, tier multipliers and food gates");
            }
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static ClassNode readClass(Path mods, Path directory, String name) throws Exception {
        ClassNode node = new ClassNode();
        String entry = name.replace('.', '/') + ".class";
        if (name.equals("net.minecraft.world.level.block.CakeBlock")) {
            new ClassReader(Files.readAllBytes(directory.resolve(entry))).accept(node, 0);
            return node;
        }
        try (var jars = Files.list(mods)) {
            for (Path path : jars.filter(path -> path.toString().endsWith(".jar")).toList()) {
                try (var jar = new JarFile(path.toFile())) {
                    var found = jar.getJarEntry(entry);
                    if (found != null) {
                        try (var stream = jar.getInputStream(found)) {
                            new ClassReader(stream).accept(node, 0);
                        }
                        return node;
                    }
                }
            }
        }
        throw new AssertionError("Installed class missing: " + name);
    }

    private static void saveHelpers(Path directory, ClassNode node) throws Exception {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, node.name, null, "java/lang/Object", null);
        for (MethodNode method : node.methods) {
            if (method.name.startsWith("serverfixes$")) method.accept(writer);
        }
        writer.visitEnd();
        Path target = directory.resolve(node.name + ".class");
        Files.createDirectories(target.getParent());
        Files.write(target, writer.toByteArray());
    }

    private static void fixtures(Path directory) throws Exception {
        var sources = new ArrayList<String>();
        sources.add("-source");
        sources.add("17");
        sources.add("-target");
        sources.add("17");
        Map<String, String> fixtures = Map.ofEntries(
            Map.entry("net.minecraftforge.coremod.api.ASMAPI", """
                public class ASMAPI {
                    public static String mapMethod(String name) { return name; }
                    public static String mapField(String name) { return name; }
                }
                """),
            Map.entry("net.minecraft.resources.ResourceLocation", """
                public class ResourceLocation {
                    public final String id;
                    public ResourceLocation(String id) { this.id = id; }
                }
                """),
            Map.entry("net.minecraft.tags.TagKey", """
                public class TagKey {
                    public final String id;
                    public TagKey(String id) { this.id = id; }
                }
                """),
            Map.entry("net.minecraft.world.level.ItemLike", "public interface ItemLike {}"),
            Map.entry("net.minecraft.world.item.Item", """
                public class Item implements net.minecraft.world.level.ItemLike {
                    public final String id;
                    public final boolean edible;
                    public Item(String id, boolean edible) { this.id = id; this.edible = edible; }
                    public boolean m_41472_() { return edible; }
                }
                """),
            Map.entry("net.minecraft.world.item.ItemStack", """
                public class ItemStack {
                    public final Item item;
                    public ItemStack(net.minecraft.world.level.ItemLike item) { this.item = (Item)item; }
                    public boolean m_204117_(net.minecraft.tags.TagKey tag) {
                        return switch (tag.id) {
                            case "cravings:reward_tier_1" -> item.id.equals("tier_1") || item.id.equals("unlisted") ||
                                item.id.equals("raw_meat");
                            case "cravings:reward_tier_2" -> item.id.equals("tier_2");
                            case "cravings:reward_tier_3" -> item.id.equals("tier_3");
                            case "cravings:reward_tier_4" -> item.id.equals("tier_4");
                            case "cravings:foods" -> item.id.equals("ordinary_food") || item.id.equals("placed") || item.id.equals("drink");
                            case "cravings:raw" -> item.id.equals("raw_meat");
                            default -> false;
                        };
                    }
                }
                """),
            Map.entry("net.minecraftforge.registries.IForgeRegistry", """
                public interface IForgeRegistry {
                    Object getValue(net.minecraft.resources.ResourceLocation location);
                    net.minecraftforge.registries.tags.ITagManager tags();
                }
                """),
            Map.entry("net.minecraftforge.registries.tags.ITagManager", """
                public interface ITagManager {
                    net.minecraft.tags.TagKey createTagKey(net.minecraft.resources.ResourceLocation location);
                }
                """),
            Map.entry("net.minecraftforge.registries.ForgeRegistries", """
                public class ForgeRegistries {
                    public static final IForgeRegistry ITEMS = new IForgeRegistry() {
                        public Object getValue(net.minecraft.resources.ResourceLocation location) {
                            return new net.minecraft.world.item.Item(location.id, true);
                        }
                        public net.minecraftforge.registries.tags.ITagManager tags() {
                            return location -> new net.minecraft.tags.TagKey(location.id);
                        }
                    };
                }
                """),
            Map.entry("net.minecraftforge.common.capabilities.Capability", "public class Capability {}"),
            Map.entry("net.minecraftforge.common.util.LazyOptional", """
                public class LazyOptional {
                    public final Object value;
                    public LazyOptional(Object value) { this.value = value; }
                    public Object orElse(Object fallback) { return value == null ? fallback : value; }
                }
                """),
            Map.entry("net.dyrohc.cravings.network.CravingsModVariables", """
                public class CravingsModVariables {
                    public static final net.minecraftforge.common.capabilities.Capability PLAYER_VARIABLES =
                        new net.minecraftforge.common.capabilities.Capability();
                    public static class PlayerVariables {
                        public final String usedItemID;
                        public PlayerVariables(String id) { usedItemID = id; }
                    }
                }
                """),
            Map.entry("net.minecraft.world.entity.Entity", """
                public class Entity {
                    public final String id;
                    public Entity(String id) { this.id = id; }
                    public net.minecraftforge.common.util.LazyOptional getCapability(
                            net.minecraftforge.common.capabilities.Capability capability) {
                        return new net.minecraftforge.common.util.LazyOptional(
                            new net.dyrohc.cravings.network.CravingsModVariables.PlayerVariables(id));
                    }
                }
                """),
            Map.entry("net.minecraft.world.entity.player.Player", """
                public class Player extends net.minecraft.world.entity.Entity {
                    public Player() { super("placed"); }
                    public net.minecraft.world.food.FoodData food() { return new net.minecraft.world.food.FoodData(); }
                }
                """),
            Map.entry("net.minecraft.world.food.FoodData", """
                public class FoodData { public void m_38707_(int hunger, float saturation) {} }
                """),
            Map.entry("net.minecraft.world.level.block.state.BlockState", "public class BlockState {}"),
            Map.entry("net.minecraft.world.level.block.CakeBlock", """
                public class CakeBlock {
                    public static void eat(net.minecraft.world.level.block.state.BlockState state,
                            net.minecraft.world.entity.player.Player player) {
                        // As left by hydration-compat, whose coremod may run first.
                        serverfixes.hydration.Cooking.cakeBite(player.food(), 2, 0.1f);
                    }
                }
                """),
            Map.entry("serverfixes.hydration.Cooking", """
                public class Cooking {
                    public static void cakeBite(net.minecraft.world.food.FoodData food, int nutrition, float saturation) {
                        food.m_38707_(nutrition, saturation);
                    }
                }
                """)
        );
        for (var entry : fixtures.entrySet()) {
            String name = entry.getKey();
            Path source = directory.resolve(name.replace('.', '/') + ".java");
            Files.createDirectories(source.getParent());
            Files.writeString(source, "package " + name.substring(0, name.lastIndexOf('.')) + ";\n" + entry.getValue());
            sources.add(source.toString());
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null || compiler.run(null, null, null, sources.toArray(String[]::new)) != 0) {
            throw new AssertionError("Could not compile bytecode fixtures");
        }
    }
}
