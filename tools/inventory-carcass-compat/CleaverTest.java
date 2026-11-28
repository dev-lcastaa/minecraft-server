import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import javax.tools.ToolProvider;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.*;

class CleaverTest {
    static final String DD = "net/yirmiri/dungeonsdelight/common/item/CleaverItem";
    static final String STACK = "net/minecraft/world/item/ItemStack";
    static Path root, work;

    public static void main(String[] args) throws Exception {
        root = Path.of(args[0]);
        work = root.resolve("tools/inventory-carcass-compat/.cleaver-test-" + UUID.randomUUID());
        Files.createDirectory(work);
        try {
            var stubs = new LinkedHashMap<String, String>();
            stubs.put("net.minecraftforge.coremod.api.ASMAPI",
                "public class ASMAPI { public static String mapMethod(String s){return s;} public static String mapField(String s){return s;} }");
            stubs.put("net.minecraft.nbt.CompoundTag", """
                public class CompoundTag {
                    public java.util.Map<String,String> data=new java.util.HashMap<>();
                    public String m_128461_(String key){return data.getOrDefault(key,"");}
                    public void m_128359_(String key,String value){data.put(key,value);}
                    public CompoundTag m_6426_(){var copy=new CompoundTag();copy.data.putAll(data);return copy;}
                }""");
            stubs.put("org.slf4j.Logger", "public interface Logger { void debug(String s,Object a,Object b); }");
            stubs.put("net.minecraft.world.item.ItemStack", """
                public class ItemStack {
                    public static final ItemStack f_41583_=new ItemStack();
                    public static final org.slf4j.Logger f_41585_=null;
                    public int damage=0,max=200; public String id="",nbt="enchanted",count="1";
                    public ItemStack(){}
                    private ItemStack(net.minecraft.nbt.CompoundTag tag){
                        id=tag.m_128461_("id"); nbt=tag.m_128461_("tag"); count=tag.m_128461_("Count");
                    }
                    public ItemStack m_41777_(){var c=new ItemStack();c.damage=damage;c.max=max;c.id=id;c.nbt=nbt;c.count=count;return c;}
                    public int m_41773_(){return damage;} public int m_41776_(){return max;}
                    public void m_41721_(int d){damage=d;}
                    public boolean m_204117_(net.minecraft.tags.TagKey t){return false;}
                }""");
            stubs.put("net.minecraft.world.item.Tier", "public interface Tier {}");
            stubs.put("net.minecraft.world.item.Item", "public class Item { public static class Properties {} }");
            stubs.put("net.minecraft.world.item.enchantment.Enchantment", "public class Enchantment {}");
            stubs.put("net.minecraft.world.item.enchantment.EnchantmentHelper", """
                public class EnchantmentHelper { public static int m_44843_(Enchantment e,net.minecraft.world.item.ItemStack s){return 0;} }
                """);
            stubs.put("net.minecraftforge.registries.RegistryObject",
                "public class RegistryObject { public Object get(){return new net.minecraft.world.item.enchantment.Enchantment();} }");
            stubs.put("net.yirmiri.dungeonsdelight.core.registry.DDEnchantments", """
                public class DDEnchantments { public static final net.minecraftforge.registries.RegistryObject SERRATED_STRIKE=new net.minecraftforge.registries.RegistryObject(); }
                """);
            stubs.put("net.minecraft.tags.TagKey", "public class TagKey {}");
            stubs.put("net.yirmiri.dungeonsdelight.core.init.DDTags", """
                public class DDTags { public static class ItemT { public static final net.minecraft.tags.TagKey FLAMING_KNIVES=new net.minecraft.tags.TagKey(); } }
                """);
            stubs.put("net.minecraft.world.level.LevelAccessor", "public interface LevelAccessor {}");
            stubs.put("net.minecraft.world.level.Level", """
                public class Level implements LevelAccessor { public boolean client; public boolean m_5776_(){return client;} }
                """);
            stubs.put("net.minecraft.world.entity.Entity", "public class Entity {}");
            stubs.put("net.minecraft.world.entity.LivingEntity", """
                public class LivingEntity extends Entity {
                    public final net.minecraft.world.level.Level level=new net.minecraft.world.level.Level();
                    public net.minecraft.world.level.Level m_9236_(){return level;}
                    public int m_20094_(){return 0;} public void m_7311_(int t){}
                }""");
            stubs.put("vectorwing.farmersdelight.common.item.KnifeItem", """
                public class KnifeItem {
                    public static int hits=0;
                    public KnifeItem(net.minecraft.world.item.Tier t,float a,float b,net.minecraft.world.item.Item.Properties p){}
                    public boolean m_7579_(net.minecraft.world.item.ItemStack s,net.minecraft.world.entity.LivingEntity a,net.minecraft.world.entity.LivingEntity b){hits++;return true;}
                }""");
            stubs.put("net.mcreator.butchersdelight.procedures.CleaverLivingEntityIsHitWithToolProcedure", """
                public class CleaverLivingEntityIsHitWithToolProcedure {
                    public static int hits=0;
                    public static void execute(net.minecraft.world.level.LevelAccessor l,net.minecraft.world.entity.Entity e){hits++;}
                }""");
            var compiler = new ArrayList<String>(List.of("-source", "17", "-target", "17", "-Xlint:-options", "-d", work.toString()));
            for (var entry : stubs.entrySet()) {
                Path file = work.resolve(entry.getKey().replace('.', '/') + ".java");
                Files.createDirectories(file.getParent());
                Files.writeString(file, "package " + entry.getKey().substring(0, entry.getKey().lastIndexOf('.')) + ";\n" + entry.getValue());
                compiler.add(file.toString());
            }
            if (ToolProvider.getSystemJavaCompiler().run(null, null, null, compiler.toArray(String[]::new)) != 0)
                throw new AssertionError("Fixture compilation failed");
            try (var loader = new URLClassLoader(new java.net.URL[]{work.toUri().toURL()}, CleaverTest.class.getClassLoader())) {
                var engine = new NashornScriptEngineFactory().getScriptEngine(new String[]{"--language=es6"}, loader);
                engine.eval(Files.readString(root.resolve("tools/inventory-carcass-compat/coremods/inventory_carcass.js")));
                var patches = (ScriptObjectMirror)engine.eval("initializeCoreMod()");
                ClassNode cleaver = read(root.resolve("mods/forge-dungeonsdelight-1.20.1-1.3.1.jar"), DD);
                apply(patches, "dungeons_butchering", cleaver);
                for (var method : cleaver.methods) new Analyzer<>(new BasicVerifier()).analyze(cleaver.name, method);
                cleaver.methods.removeIf(m -> !Set.of("<init>", "m_7579_", "hasCraftingRemainingItem", "getCraftingRemainingItem").contains(m.name));
                save(cleaver);
                Path mc = Path.of(args[1]);
                ClassNode vanillaStack = read(mc, STACK);
                MethodNode of = vanillaStack.methods.stream().filter(m -> m.name.equals("m_41712_")).findFirst().orElseThrow();
                apply(patches, "saved_cleaver_migration", of);
                new Analyzer<>(new BasicVerifier()).analyze(STACK, of);
                ClassNode stubStack = new ClassNode();
                new ClassReader(Files.readAllBytes(work.resolve(STACK + ".class"))).accept(stubStack, 0);
                stubStack.methods.add(of); save(stubStack);
                for (String name : List.of("ButchersdelightModTabs", "ButchersdelightModJeiInformation")) {
                    var node = read(root.resolve("mods/Butchersdelight beta 1.20.1 2.1.0.jar"), "net/mcreator/butchersdelight/init/" + name);
                    apply(patches, "retire_cleaver_" + name, node);
                    for (var method : node.methods) for (var insn : method.instructions)
                        if (insn instanceof FieldInsnNode f && f.name.equals("CLEAVER")) throw new AssertionError("Retired native creative/JEI reference");
                }
                for (String name : List.of("net/yirmiri/dungeonsdelight/common/item/StainedCleaverItem",
                        "net/yirmiri/dungeonsdelight/integration/common/INCleaverItem")) {
                    var node = read(root.resolve("mods/forge-dungeonsdelight-1.20.1-1.3.1.jar"), name);
                    if (!node.superName.equals(DD) ||
                        node.methods.stream().anyMatch(m -> m.name.equals("getCraftingRemainingItem") || m.name.equals("hasCraftingRemainingItem")))
                        throw new AssertionError("All cleavers must inherit patched remainders");
                    for (var method : node.methods) {
                        if (!method.name.equals("m_7579_")) continue;
                        long delegation = 0;
                        for (var insn : method.instructions) {
                            if (insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESPECIAL &&
                                call.owner.equals(DD) && call.name.equals("m_7579_")) delegation++;
                        }
                        if (delegation != 1) throw new AssertionError("Every overriding cleaver must call the patched base melee exactly once");
                    }
                }
                verifyExecution(loader);
            }
            System.out.println("Dungeons cleaver native melee, remainders, retirement and serialized migration passed");
        } finally {
            try (var paths = Files.walk(work)) {
                for (var p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }

    static void verifyExecution(ClassLoader loader) throws Exception {
        Class<?> stack = loader.loadClass(STACK.replace('/', '.'));
        Class<?> entity = loader.loadClass("net.minecraft.world.entity.LivingEntity");
        Class<?> cleaver = loader.loadClass(DD.replace('/', '.'));
        Object tool = cleaver.getConstructors()[0].newInstance(1f, null, 1f, -2f, null);
        Object target = entity.getConstructor().newInstance(), attacker = entity.getConstructor().newInstance();
        Object item = stack.getConstructor().newInstance();
        var hit = cleaver.getMethod("m_7579_", stack, entity, entity);
        if (!(boolean)hit.invoke(tool, item, target, attacker)) throw new AssertionError("Native melee return changed");
        Class<?> bonus = loader.loadClass("net.mcreator.butchersdelight.procedures.CleaverLivingEntityIsHitWithToolProcedure");
        if (bonus.getField("hits").getInt(null) != 1) throw new AssertionError("Native animal/hoglin procedure not invoked exactly once");
        Object level = entity.getField("level").get(target);
        level.getClass().getField("client").setBoolean(level, true);
        hit.invoke(tool, item, target, attacker);
        if (bonus.getField("hits").getInt(null) != 1) throw new AssertionError("Client must not duplicate butchering damage");
        if (loader.loadClass("vectorwing.farmersdelight.common.item.KnifeItem").getField("hits").getInt(null) != 2)
            throw new AssertionError("Existing knife durability/combat must remain intact");
        var remainder = cleaver.getMethod("getCraftingRemainingItem", stack);
        stack.getField("damage").setInt(item, 198);
        Object result = remainder.invoke(tool, item);
        if (stack.getField("damage").getInt(result) != 199 || stack.getField("damage").getInt(item) != 198 ||
            !stack.getField("nbt").get(result).equals("enchanted")) throw new AssertionError("Remainder must preserve NBT and not mutate input");
        stack.getField("damage").setInt(item, 199);
        if (remainder.invoke(tool, item) != stack.getField("f_41583_").get(null)) throw new AssertionError("Exhausted crafting remainder must break");
        Class<?> tag = loader.loadClass("net.minecraft.nbt.CompoundTag");
        var put = tag.getMethod("m_128359_", String.class, String.class);
        for (String id : List.of("butchersdelight:cleaver", "minecraft:iron_axe", "dungeonsdelight:stained_cleaver")) {
            Object data = tag.getConstructor().newInstance();
            put.invoke(data, "id", id); put.invoke(data, "tag", "{Damage:123,Enchantments:[...],display:{Name:'Named'}}");
            put.invoke(data, "Count", "1");
            Object loaded = stack.getMethod("m_41712_", tag).invoke(null, data);
            if (!stack.getField("id").get(loaded).equals(id.equals("butchersdelight:cleaver") ? "dungeonsdelight:iron_cleaver" : id) ||
                !stack.getField("nbt").get(loaded).equals("{Damage:123,Enchantments:[...],display:{Name:'Named'}}") ||
                !stack.getField("count").get(loaded).equals("1") ||
                !tag.getMethod("m_128461_", String.class).invoke(data, "id").equals(id))
                throw new AssertionError("Migration must change only the old id without modifying stored input");
        }
    }

    static ClassNode read(Path jar, String name) throws Exception {
        try (var zip = new JarFile(jar.toFile())) {
            ClassNode node = new ClassNode();
            new ClassReader(zip.getInputStream(zip.getJarEntry(name + ".class")).readAllBytes()).accept(node, 0);
            return node;
        }
    }
    static void apply(ScriptObjectMirror patches, String name, Object node) {
        var patch = (ScriptObjectMirror)patches.get(name);
        ((ScriptObjectMirror)patch.get("transformer")).call(null, node);
    }
    static void save(ClassNode node) throws Exception {
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        node.accept(writer);
        Path file = work.resolve(node.name + ".class");
        Files.createDirectories(file.getParent()); Files.write(file, writer.toByteArray());
    }
}
