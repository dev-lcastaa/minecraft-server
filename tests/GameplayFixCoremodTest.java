import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

/** Applies the newest coremods to the installed classes and checks that each patched method still verifies. */
class GameplayFixCoremodTest {
    static javax.script.ScriptEngine engine;

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        String libraries = System.getenv("MC_LIBRARIES");
        if (libraries == null) libraries = System.getProperty("user.home") + "/.local/share/ModrinthApp/meta/libraries";
        Path minecraft = Path.of(libraries).resolve(
            "net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar");

        load(root, "tools/pack-overhaul-compat/coremods/carry_dogs.js");
        patch(jar(root, "carryon-"), "tschipp/carryon/common/carry/PickupHandler", "carry_other_players_dogs",
            "tryPickupEntity", "serverfixes/overhaul/CarryDogs");

        load(root, "tools/pack-overhaul-compat/coremods/zombification_arrow.js");
        patch(minecraft, "net/minecraft/world/item/TippedArrowItem", "zombification_arrow_tooltip",
            "m_7373_", "serverfixes/overhaul/Zombification");

        load(root, "tools/hydration-compat/coremods/kettle_times.js");
        patch(jar(root, "farmersrespite-"), "umpaz/farmersrespite/common/crafting/KettleRecipe", "kettle_brew_time",
            "getBrewTime", "serverfixes/hydration/KettleTimes");

        load(root, "tools/pack-overhaul-compat/coremods/backrooms_entry.js");
        patch(jar(root, "mbackrooms-"), "fr/meulti/mbackrooms/event/BackroomsEnteringHandler/SuffocationEventHandler",
            "backrooms_damage_teleport", "onEntityAttacked", null);
        ClassNode map = read(minecraft, "net/minecraft/server/level/ChunkMap");
        engine.put("clazz", map);
        engine.eval("initializeCoreMod().backrooms_level_seed.transformer(clazz)");
        for (MethodNode method : map.methods) if (method.name.equals("<init>")) verify(map, method);

        load(root, "tools/inventory-carcass-compat/coremods/inventory_carcass.js");
        Path butcher = root.resolve("mods/Butchersdelight beta 1.20.1 2.1.0.jar");
        String procedures = "net/mcreator/butchersdelight/procedures/";
        for (String[] drop : new String[][] {{"strider_slice", "ProhookedstriderProcedure"},
                {"hoglin_hide", "ProhookedhoglinProcedure"}}) {
            MethodNode method = patch(butcher, procedures + drop[1], drop[0], "execute", null);
            for (var node : method.instructions) {
                if (node instanceof LdcInsnNode constant && constant.cst instanceof String text
                        && (text.equals("nethersdelight") || text.contains("\"nethersdelight:")))
                    throw new AssertionError("Nether's Delight drop remains in " + drop[1] + ": " + text);
            }
        }
        System.out.println("New gameplay coremods apply and verify");
    }

    static void load(Path root, String script) throws Exception {
        engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(root.resolve(script)));
    }

    static Path jar(Path root, String prefix) throws Exception {
        try (var mods = Files.list(root.resolve("mods"))) {
            return mods.filter(path -> path.getFileName().toString().startsWith(prefix)).findFirst().orElseThrow();
        }
    }

    static ClassNode read(Path path, String name) throws Exception {
        try (var jar = new JarFile(path.toFile());
                InputStream stream = jar.getInputStream(jar.getEntry(name + ".class"))) {
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }

    static MethodNode patch(Path path, String owner, String patch, String name, String hook) throws Exception {
        ClassNode node = read(path, owner);
        // Generated procedures overload execute(); the coremods target the one with the body.
        MethodNode method = node.methods.stream().filter(m -> m.name.equals(name))
            .max(java.util.Comparator.comparingInt(m -> m.instructions.size())).orElseThrow();
        engine.put("method", method);
        engine.eval("initializeCoreMod()." + patch + ".transformer(method)");
        if (hook != null) {
            boolean called = false;
            for (var instruction : method.instructions)
                called |= instruction instanceof MethodInsnNode call && call.owner.equals(hook);
            if (!called) throw new AssertionError(patch + " does not call " + hook);
        }
        verify(node, method);
        return method;
    }

    static void verify(ClassNode owner, MethodNode method) throws Exception {
        method.maxStack += 4;
        new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
    }
}
