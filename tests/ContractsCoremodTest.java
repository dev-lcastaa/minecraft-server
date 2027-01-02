import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.jar.JarFile;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

class ContractsCoremodTest {
    static final String COMPAT = "serverfixes/contracts/Compat";
    static final String BASE = "dev/flomik/farmerscontracts/";

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Path jar = root.resolve("mods/farmerscontracts-1.0.3-forge-1.20.1.jar");
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(root.resolve("tools/contracts-compat/coremods/contracts.js")));

        MethodNode apply = method(jar, "contract/ContractDataReloadListener", "apply");
        transform(engine, "contracts_recipe_reload", apply);
        int redirected = 0;
        for (var node : apply.instructions)
            if (node instanceof MethodInsnNode call && call.name.equals("reload")) {
                if (call.owner.equals(BASE + "contract/RecipeCostSolver"))
                    throw new AssertionError("Solver reload not redirected");
                if (call.owner.equals(COMPAT)) redirected++;
            }
        if (redirected != 1) throw new AssertionError("Expected one redirected reload");
        rejects(engine, "contracts_recipe_reload", apply);

        MethodNode cost = null;
        for (var m : read(jar, BASE + "contract/RecipeCostSolver.class").methods)
            if (m.name.equals("costOf") && m.desc.equals("(Lnet/minecraft/resources/ResourceLocation;)D")) cost = m;
        transform(engine, "contracts_live_recipes", cost);
        var head = cost.instructions.getFirst();
        while (head.getOpcode() < 0) head = head.getNext();
        if (!(head instanceof MethodInsnNode refresh) || !refresh.owner.equals(COMPAT) || !refresh.name.equals("refresh"))
            throw new AssertionError("Live recipe refresh must run before pricing");
        rejects(engine, "contracts_live_recipes", cost);

        MethodNode simulate = method(jar, "contract/ContractGenerator", "simulate");
        transform(engine, "contracts_xp", simulate);
        int xp = 0;
        for (var node : simulate.instructions)
            if (node instanceof FieldInsnNode field && field.owner.equals(COMPAT) && field.name.equals("XP_PER_WORTH")
                    && node.getNext().getOpcode() == Opcodes.DMUL) xp++;
        if (xp != 1) throw new AssertionError("Contract XP multiplier not replaced");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
            .analyze(BASE + "contract/ContractGenerator", simulate);
        rejects(engine, "contracts_xp", simulate);

        transform(engine, "contracts_tier_pay", simulate);
        int returns = 0;
        for (var node : simulate.instructions)
            if (node.getOpcode() == Opcodes.ARETURN) {
                if (!(node.getPrevious() instanceof MethodInsnNode call) || !call.name.equals("payByTier"))
                    throw new AssertionError("A generated contract skips tier pay");
                returns++;
            }
        if (returns == 0) throw new AssertionError("No contract return found");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
            .analyze(BASE + "contract/ContractGenerator", simulate);

        MethodNode inject = method(jar, "worldgen/VillagePoolInjector", "inject");
        transform(engine, "contracts_village_pool", inject);
        boolean mapped = false;
        for (var node : inject.instructions) {
            if (node instanceof LdcInsnNode ldc && "templates".equals(ldc.cst))
                throw new AssertionError("Mojang field name left in production reflection");
            if (node instanceof LdcInsnNode ldc && "f_210560_".equals(ldc.cst)) mapped = true;
        }
        if (!mapped) throw new AssertionError("Village template field not mapped to SRG");
        rejects(engine, "contracts_village_pool", inject);

        pricing(root);
        System.out.println("ok");
    }

    static void pricing(Path root) throws Exception {
        Map<ResourceLocation, JsonElement> raw = new LinkedHashMap<>();
        try (var respite = new JarFile(Files.list(root.resolve("mods"))
                .filter(p -> p.getFileName().toString().startsWith("farmersrespite-1.20.1-")).findFirst().orElseThrow()
                .toFile())) {
            raw.put(new ResourceLocation("farmersrespite:brewing/apple_cider_from_water"), JsonParser.parseReader(
                new java.io.InputStreamReader(respite.getInputStream(
                    respite.getJarEntry("data/farmersrespite/recipes/brewing/apple_cider_from_water.json")))));
        }
        raw.put(new ResourceLocation("test:pour_cider"), JsonParser.parseString(
            "{\"type\":\"farmersrespite:kettle_pouring\",\"amount\":250,\"container\":{\"item\":\"minecraft:glass_bottle\"},"
                + "\"fluid\":\"farmersrespite:apple_cider\",\"output\":{\"item\":\"farmersrespite:apple_cider\",\"count\":1}}"));
        raw.put(new ResourceLocation("test:monster_stew"), JsonParser.parseString(
            "{\"type\":\"dungeonsdelight:monster_cooking\",\"ingredients\":[{\"item\":\"minecraft:beef\"},"
                + "{\"item\":\"minecraft:carrot\"}],\"result\":{\"item\":\"dungeonsdelight:test_stew\"},"
                + "\"container\":{\"item\":\"minecraft:bowl\"}}"));
        var solver = isolatedSolver(root.resolve("mods/farmerscontracts-1.0.3-forge-1.20.1.jar"));
        solver.getMethod("reload", Map.class).invoke(null,
            serverfixes.contracts.RecipeTranslator.translateAll(raw, Map.of()));
        var costOf = solver.getMethod("costOf", ResourceLocation.class);
        // Compat.refresh() is not involved here: the real solver is fed the translated reload map directly.
        double cider = (double) costOf.invoke(null, new ResourceLocation("farmersrespite:apple_cider"));
        double stew = (double) costOf.invoke(null, new ResourceLocation("dungeonsdelight:test_stew"));
        // (apple 1 + sugar 1 + 4 water units at 0) * 1.15 / 4 units, then * 1.15 for pouring one unit.
        close(cider, 2 * 1.15 / 4 * 1.15, "kettle bottle");
        close(stew, (3 + 1) * 1.15, "Monster Pot serving");
    }

    /**
     * Loads the real solver without bootstrapping Minecraft: only its static item-registry key is stubbed.
     * Any unknown-item fallback would still hit the unbootstrapped registries and fail the test.
     */
    static Class<?> isolatedSolver(Path jar) throws Exception {
        var writer = new org.objectweb.asm.ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "net/minecraft/core/registries/Registries", null,
            "java/lang/Object", null);
        writer.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "f_256913_", "Lnet/minecraft/resources/ResourceKey;",
            null, null).visitEnd();
        writer.visitEnd();
        byte[] registries = writer.toByteArray();
        var parent = ContractsCoremodTest.class.getClassLoader();
        var loader = new java.net.URLClassLoader(new java.net.URL[] {jar.toUri().toURL()}, parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                synchronized (getClassLoadingLock(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null && name.equals("net.minecraft.core.registries.Registries"))
                        loaded = defineClass(name, registries, 0, registries.length);
                    if (loaded == null && name.startsWith("dev.flomik.")) loaded = findClass(name);
                    if (loaded == null) loaded = parent.loadClass(name);
                    if (resolve) resolveClass(loaded);
                    return loaded;
                }
            }
        };
        return Class.forName("dev.flomik.farmerscontracts.contract.RecipeCostSolver", true, loader);
    }

    static void close(double actual, double expected, String what) {
        if (Math.abs(actual - expected) > 1e-9) throw new AssertionError(what + " priced " + actual + " not " + expected);
    }

    static MethodNode method(Path jar, String owner, String name) throws Exception {
        return read(jar, BASE + owner + ".class").methods.stream().filter(m -> m.name.equals(name)
            && !m.desc.startsWith("(Ljava/lang/Object;")).findFirst().orElseThrow();
    }

    static void transform(javax.script.ScriptEngine engine, String name, MethodNode method) throws Exception {
        engine.put("method", method);
        engine.eval("initializeCoreMod()." + name + ".transformer(method)");
    }

    static void rejects(javax.script.ScriptEngine engine, String name, MethodNode method) {
        try {
            transform(engine, name, method);
        } catch (Exception expected) {
            return;
        }
        throw new AssertionError(name + " silently accepted a changed target");
    }

    static ClassNode read(Path path, String entry) throws Exception {
        try (var jar = new JarFile(path.toFile())) {
            var node = new ClassNode();
            new ClassReader(jar.getInputStream(jar.getJarEntry(entry))).accept(node, 0);
            return node;
        }
    }
}
