package serverfixes.forgescale;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

// Runs the patched ConditionReference and VisitedEntry, with the switch on or off.
public final class ForgeScalePredicateRefsTest {
    private static final String LOOT = "net.minecraft.world.level.storage.loot.";
    private static final String REFERENCE = LOOT + "predicates.ConditionReference";
    private static final String VISITED = LOOT + "LootContext$VisitedEntry";

    public static void main(String[] args) throws Exception {
        var reference = loader(Path.of(args[0]));
        var type = reference.loadClass(REFERENCE);
        var constructor = type.getDeclaredConstructor(ResourceLocation.class);
        constructor.setAccessible(true);
        var condition = constructor.newInstance(new ResourceLocation("test", "named"));
        @SuppressWarnings("unchecked")
        Predicate<Object> test = (Predicate<Object>) condition;
        var resolverType = reference.loadClass(LOOT + "LootDataResolver");
        var managerType = reference.loadClass(LOOT + "LootDataManager");
        var context = reference.loadClass(LOOT + "LootContext").getConstructor(resolverType);
        var target = managerType.getField("target");
        var lookups = managerType.getField("lookups");

        var first = managerType.getConstructor().newInstance();
        // A missing target is looked up every time, so it can appear later.
        if (test.test(context.newInstance(first)) || test.test(context.newInstance(first)))
            throw new AssertionError("Missing predicate passed");
        if (lookups.getInt(first) != 2) throw new AssertionError("Missing target was remembered");
        var results = new boolean[] {true};
        target.set(first, condition(results));
        for (int i = 0; i < 3; i++)
            if (!test.test(context.newInstance(first))) throw new AssertionError("Target result lost");
        results[0] = false;
        if (test.test(context.newInstance(first))) throw new AssertionError("Target was not re-tested");
        int expected = PredicateRefs.ENABLED ? 3 : 6;
        if (lookups.getInt(first) != expected) throw new AssertionError("Lookups: " + lookups.getInt(first));

        // A reload means a new manager, which must be asked again.
        var reloaded = managerType.getConstructor().newInstance();
        target.set(reloaded, condition(new boolean[] {true}));
        if (!test.test(context.newInstance(reloaded)) || lookups.getInt(reloaded) != 1)
            throw new AssertionError("Old target kept after reload");

        // A reference to itself is still stopped.
        var looping = managerType.getConstructor().newInstance();
        target.set(looping, condition);
        if (test.test(context.newInstance(looping))) throw new AssertionError("Recursion not detected");

        visitedEntries();
    }

    private static Object condition(boolean[] result) {
        return Proxy.newProxyInstance(LootItemCondition.class.getClassLoader(),
            new Class<?>[] {LootItemCondition.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "test" -> result[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> null;
            });
    }

    private static void visitedEntries() throws Exception {
        var loader = loader(null);
        var entry = loader.loadClass(VISITED);
        var dataType = loader.loadClass(LOOT + "LootDataType");
        var constructor = entry.getConstructor(dataType, Object.class);
        var data = dataType.getField("f_278407_").get(null);
        var value = new String("same");
        Object one = constructor.newInstance(data, value), again = constructor.newInstance(data, value);
        Object copy = constructor.newInstance(data, new String("same"));
        if (!one.equals(again) || one.hashCode() != again.hashCode() || one.equals(value) || one.equals(null))
            throw new AssertionError("Same entry differs");
        // Vanilla compares values with equals; the switch compares the instances themselves.
        if (one.equals(copy) == PredicateRefs.ENABLED) throw new AssertionError("Wrong comparison");
    }

    // With stubs, loads the patched reference; without, the patched record over a stub data type.
    private static ClassLoader loader(Path stubs) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScalePredicateRefsTest.class.getResourceAsStream("/coremods/predicate_refs.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hooks = initializeCoreMod()");
        String target = stubs != null ? REFERENCE : VISITED;
        var owner = new ClassNode();
        new ClassReader(target).accept(owner, 0);
        engine.put("owner", owner);
        if (stubs != null) {
            engine.eval("hooks.forgescale_predicate_reference.transformer(owner)");
        } else {
            for (var hook : new String[] {"forgescale_visited_hash", "forgescale_visited_equals"}) {
                String name = (String) engine.eval("hooks." + hook + ".target.methodName");
                String desc = (String) engine.eval("hooks." + hook + ".target.methodDesc");
                MethodNode method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                    .findFirst().orElseThrow();
                engine.put("method", method);
                engine.eval("hooks." + hook + ".transformer(method)");
            }
        }
        for (var method : owner.methods) new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] patched = writer.toByteArray();
        Path compiled = stubs != null ? stubs : Path.of(System.getProperty("stubs"));
        return new ClassLoader(ForgeScalePredicateRefsTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                var file = compiled.resolve(wanted.replace('.', '/') + ".class");
                if (!wanted.equals(target) && !Files.exists(file)) return super.loadClass(wanted, resolve);
                var loaded = findLoadedClass(wanted);
                if (loaded != null) return loaded;
                try {
                    byte[] bytes = wanted.equals(target) ? patched : Files.readAllBytes(file);
                    return defineClass(wanted, bytes, 0, bytes.length);
                } catch (IOException error) {
                    throw new ClassNotFoundException(wanted, error);
                }
            }
        };
    }
}
