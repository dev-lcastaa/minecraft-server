import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

class PackOverhaulCoremodTest {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/overhaul.js")));
        String libraries = System.getenv("MC_LIBRARIES");
        if (libraries == null) libraries = System.getProperty("user.home") + "/.local/share/ModrinthApp/meta/libraries";
        Path minecraft = Path.of(libraries).resolve(
            "net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar");
        ClassNode menu = read(minecraft, "net/minecraft/world/inventory/EnchantmentMenu.class");
        var method = menu.methods.stream().filter(m -> m.name.equals("m_39471_")).findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("initializeCoreMod().table_rolls.transformer(method)");
        int calls = 0;
        for (var node : method.instructions) {
            if (node instanceof MethodInsnNode call && call.owner.equals("serverfixes/overhaul/Compat")) {
                if (!call.name.equals("select") || !call.desc.equals(
                        "(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/item/ItemStack;IZ)Ljava/util/List;"))
                    throw new AssertionError("Wrong selection descriptor");
                calls++;
            }
        }
        if (calls != 1) throw new AssertionError("Table call not redirected");
        ClassNode sack = read(root.resolve("mods/supplementaries-1.20-3.1.44-forge.jar"),
            "net/mehvahdjukaar/supplementaries/common/items/SackItem.class");
        Map<String, Integer> sizes = new java.util.HashMap<>();
        for (var m : sack.methods) sizes.put(m.name + m.desc, m.instructions.size());
        engine.put("clazz", sack);
        engine.eval("initializeCoreMod().sack_clicks.transformer(clazz)");
        int interactions = 0;
        for (var m : sack.methods) {
            if (m.instructions.size() != sizes.get(m.name + m.desc))
                throw new AssertionError("Native inventory code was removed");
            for (var node : m.instructions) {
                if (node instanceof MethodInsnNode call) {
                    if (call.name.equals("isShulkerDropInOn")) throw new AssertionError("Sack gate remains");
                    if (call.name.equals("tryInteractingWithContainerItem")) interactions++;
                }
            }
            if (m.name.equals("m_142095_") && m.instructions.getFirst().getOpcode() == Opcodes.ICONST_1)
                throw new AssertionError("Sack nesting protection changed");
        }
        if (interactions != 2) throw new AssertionError("Both native click handlers must remain");
        boolean rejected = false;
        try { engine.eval("initializeCoreMod().sack_clicks.transformer(clazz)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Missing targets silently accepted");
        ClassNode sounds = read(minecraft, "net/minecraft/client/sounds/SoundEngine.class");
        var tick = sounds.methods.stream().filter(m -> m.name.equals("m_120326_")).findFirst().orElseThrow();
        engine.put("method", tick);
        engine.eval("initializeCoreMod().sound_tick_snapshot.transformer(method)");
        int copies = 0;
        for (var node : tick.instructions) {
            if (node instanceof org.objectweb.asm.tree.FieldInsnNode field && field.name.equals("f_120228_")) {
                var created = node.getNext();
                if (created instanceof MethodInsnNode direct && direct.name.equals("iterator"))
                    throw new AssertionError("Ticking sounds iterated without a copy");
                if (!(created instanceof org.objectweb.asm.tree.TypeInsnNode type) || !type.desc.equals("java/util/ArrayList"))
                    continue;
                var init = created.getNext().getNext().getNext();
                if (!(init instanceof MethodInsnNode call) || !call.name.equals("<init>")
                        || !(init.getNext() instanceof MethodInsnNode it) || !it.name.equals("iterator"))
                    throw new AssertionError("Copy must feed the original iterator call");
                copies++;
            }
        }
        if (copies != 1) throw new AssertionError("Expected exactly one ticking-sound copy");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
            .analyze(sounds.name, tick);
        rejected = false;
        try { engine.eval("initializeCoreMod().sound_tick_snapshot.transformer(method)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Sound loop guard accepted an already patched method");
        verifyVaultLookup(root, engine);
        verifyVillagerRestock(root, minecraft, engine);
        verifyRaidHornVolume(root, engine);
        System.out.println("Installed villager/table/sack/sound/vault/tank/raid-horn coremod targets and fail-fast guards passed");
    }

    static void verifyRaidHornVolume(Path root, javax.script.ScriptEngine engine) throws Exception {
        Path jarPath = root.resolve("mods/immersive_pillagers-forge-0.1.5+1.20.1.jar");
        ClassNode horde = read(jarPath, "net/conczin/immersive_pillagers/hordes/HordeSpawnUtil.class");
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/raid_horn_volume.js")));
        var method = horde.methods.stream().filter(m -> m.name.equals("soundAlarm")
                && m.desc.equals("(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)V"))
                .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("initializeCoreMod().raid_horn_volume.transformer(method)");
        int normalVolume = 0;
        int originalVolume = 0;
        for (var node : method.instructions) {
            if (!(node instanceof org.objectweb.asm.tree.LdcInsnNode ldc)
                    || !(ldc.cst instanceof Float volume)) continue;
            if (volume.floatValue() == 1.0f) normalVolume++;
            if (volume.floatValue() == 128.0f) originalVolume++;
        }
        if (normalVolume != 1 || originalVolume != 0)
            throw new AssertionError("Raid horn alarm must use normal volume instead of 128x");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
                .analyze(horde.name, method);
        boolean rejected = false;
        try { engine.eval("initializeCoreMod().raid_horn_volume.transformer(method)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Raid horn transformer accepted an already-patched method");
    }

    static void verifyVillagerRestock(Path root, Path minecraft, javax.script.ScriptEngine engine) throws Exception {
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/villager_restock.js")));
        ClassNode villagers = read(minecraft, "net/minecraft/world/entity/npc/Villager.class");
        engine.put("clazz", villagers);
        engine.eval("initializeCoreMod().villager_restock_limit.transformer(clazz)");
        for (String name : new String[] {"m_35521_", "m_35522_"}) {
            var method = villagers.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
            int sixes = 0;
            for (var node : method.instructions) {
                if (node instanceof org.objectweb.asm.tree.IntInsnNode value && value.operand == 6) sixes++;
            }
            if (sixes != 1) throw new AssertionError("Villager restock limit not raised in " + name);
            new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
                .analyze(villagers.name, method);
        }
        boolean rejected = false;
        try { engine.eval("initializeCoreMod().villager_restock_limit.transformer(clazz)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Restock transformer accepted already-patched methods");
    }

    static void verifyVaultLookup(Path root, javax.script.ScriptEngine engine) throws Exception {
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/create_vault_controller.js")));
        verifyControllerLookup(root, engine, "create_vault_controller",
                "com/simibubi/create/content/logistics/vault/ItemVaultBlockEntity.class");
        verifyControllerLookup(root, engine, "create_tank_controller",
                "com/simibubi/create/content/fluids/tank/FluidTankBlockEntity.class");
    }

    static void verifyControllerLookup(Path root, javax.script.ScriptEngine engine, String coremod, String entry)
            throws Exception {
        var clazz = read(root.resolve("mods/create-1.20.1-6.0.8.jar"), entry);
        var transformer = "initializeCoreMod()." + coremod;
        engine.put("controllerClass", clazz.name.replace('/', '.'));
        if (!Boolean.TRUE.equals(engine.eval(transformer + ".target.class === controllerClass")))
            throw new AssertionError("Wrong coremod class for " + coremod);
        var name = engine.eval(transformer + ".target.methodName");
        var desc = engine.eval(transformer + ".target.methodDesc");
        var controller = clazz.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                .findFirst().orElseThrow();
        engine.put("method", controller);
        engine.eval(transformer + ".transformer(method)");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
                .analyze(clazz.name, controller);
        int lookups = 0;
        for (var node : controller.instructions) {
            if (!(node instanceof MethodInsnNode call)) continue;
            if (call.name.equals("m_7702_")) throw new AssertionError("Blocking controller lookup remains: " + coremod);
            if (call.owner.equals("serverfixes/overhaul/VaultController")
                    && call.name.equals("getBlockEntityIfLoaded") && call.getOpcode() == Opcodes.INVOKESTATIC
                    && call.desc.equals("(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)"
                            + "Lnet/minecraft/world/level/block/entity/BlockEntity;")) lookups++;
        }
        if (lookups != 1) throw new AssertionError("Controller lookup not redirected: " + coremod);
    }

    static ClassNode read(Path path, String entry) throws Exception {
        try (var jar = new JarFile(path.toFile())) {
            var node = new ClassNode();
            new ClassReader(jar.getInputStream(jar.getJarEntry(entry))).accept(node, 0);
            return node;
        }
    }
}
