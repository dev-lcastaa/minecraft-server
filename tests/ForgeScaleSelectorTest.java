package serverfixes.forgescale;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

// Runs the patched EntityLookup, the per-type index and the reordered alive filter.
public final class ForgeScaleSelectorTest {
    private static final String LOOKUP = "net.minecraft.world.level.entity.EntityLookup";
    private static final String PARSER = "net.minecraft.commands.arguments.selector.EntitySelectorParser";

    public static void main(String[] args) throws Exception {
        filterOrder();
        index();
        // The parser cannot run without registries; check the patched bytecode verifies.
        patch(PARSER, "forgescale_alive_last");
    }

    private static void filterOrder() {
        var calls = new ArrayList<String>();
        Predicate<Integer> alive = value -> { calls.add("alive"); return value != 0; };
        Predicate<Integer> filtered = AliveLast.of(alive)
            .and(value -> { calls.add("even"); return value % 2 == 0; })
            .and(value -> { calls.add("small"); return value < 10; });
        for (int value = 0; value < 20; value++)
            if (filtered.test(value) != (value != 0 && value % 2 == 0 && value < 10))
                throw new AssertionError("Filter result changed for " + value);
        calls.clear();
        filtered.test(3);
        filtered.test(4);
        var expected = TypedEntityMap.ENABLED ? List.of("even", "even", "small", "alive") : List.of("alive", "even",
            "alive", "even", "small");
        if (!calls.equals(expected)) throw new AssertionError("Filter order: " + calls);
        if (!AliveLast.of(alive).test(1) || AliveLast.of(alive).test(0)) throw new AssertionError("Bare filter");
    }

    private static void index() throws Exception {
        var type = patch(LOOKUP, "forgescale_typed_entities_create", "forgescale_typed_entities_scan");
        var lookup = type.getConstructor().newInstance();
        var add = type.getMethod("m_156814_", EntityAccess.class);
        var remove = type.getMethod("m_156822_", EntityAccess.class);
        var scan = type.getMethod("m_260822_", EntityTypeTest.class, AbortableIterationConsumer.class);
        var mapField = type.getDeclaredField("f_156807_");
        mapField.setAccessible(true);
        var map = mapField.get(lookup);
        if (map instanceof TypedEntityMap<?> != (TypedEntityMap.ENABLED || SolidEntities.ENABLED))
            throw new AssertionError("Wrong map: " + map.getClass());

        var keys = new Object[] {new Object(), new Object(), new Object()};
        var live = new ArrayList<EntityAccess>();
        var random = new Random(7);
        for (int step = 0; step < 3000; step++) {
            if (!live.isEmpty() && random.nextInt(3) == 0) {
                remove.invoke(lookup, live.remove(random.nextInt(live.size())));
            } else {
                var entity = entity(step, keys[random.nextInt(keys.length)]);
                add.invoke(lookup, entity);
                live.add(entity);
            }
            if (step % 250 != 0) continue;
            var all = new ArrayList<EntityAccess>();
            scan.invoke(lookup, everything(), (AbortableIterationConsumer<EntityAccess>) value -> {
                all.add(value);
                return AbortableIterationConsumer.Continuation.CONTINUE;
            });
            if (!all.equals(live)) throw new AssertionError("Full scan changed at " + step);
            if (!(map instanceof TypedEntityMap<?> typed)) continue;
            for (var key : keys) {
                var indexed = new ArrayList<Object>();
                typed.of(key).forEach(indexed::add);
                var expected = all.stream().filter(value -> ((TypedEntityMap.Keyed) value).key() == key).toList();
                if (!indexed.equals(expected)) throw new AssertionError("Index order differs at " + step);
            }
        }
        // Only a real EntityType uses the index; every other test keeps the full scan.
        if (TypedEntityMap.visit(map, everything(), value -> AbortableIterationConsumer.Continuation.CONTINUE))
            throw new AssertionError("Index used for a general test");
    }

    private static EntityTypeTest<EntityAccess, EntityAccess> everything() {
        return new EntityTypeTest<>() {
            @Override public EntityAccess m_141992_(EntityAccess value) { return value; }
            @Override public Class<? extends EntityAccess> m_142225_() { return EntityAccess.class; }
        };
    }

    private static EntityAccess entity(int id, Object key) {
        var uuid = new UUID(0, id);
        return (EntityAccess) Proxy.newProxyInstance(ForgeScaleSelectorTest.class.getClassLoader(),
            new Class<?>[] {EntityAccess.class, TypedEntityMap.Keyed.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "m_19879_" -> id;
                case "m_20148_" -> uuid;
                case "key" -> key;
                case "hashCode" -> id;
                case "equals" -> proxy == args[0];
                case "toString" -> "entity " + id;
                default -> null;
            });
    }

    private static Class<?> patch(String target, String... hooks) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleSelectorTest.class.getResourceAsStream("/coremods/selectors.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hooks = initializeCoreMod()");
        var owner = new ClassNode();
        new ClassReader(target).accept(owner, 0);
        for (var hook : hooks) {
            String name = (String) engine.eval("hooks." + hook + ".target.methodName");
            String desc = (String) engine.eval("hooks." + hook + ".target.methodDesc");
            MethodNode method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                .findFirst().orElseThrow();
            engine.put("method", method);
            engine.eval("hooks." + hook + ".transformer(method)");
            new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        }
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] patched = writer.toByteArray();
        var loader = new ClassLoader(ForgeScaleSelectorTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                if (!wanted.equals(target)) return super.loadClass(wanted, resolve);
                var loaded = findLoadedClass(wanted);
                return loaded != null ? loaded : defineClass(wanted, patched, 0, patched.length);
            }
        };
        return Class.forName(target, false, loader);
    }
}
