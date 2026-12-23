package serverfixes.forgescale;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

// Parallel filtering against a serial pass, which filters qualify, and the patched level query.
public final class ForgeScaleParallelSelectTest {
    public static void main(String[] args) throws Exception {
        classification();
        order();
        link();
    }

    private static void classification() {
        String here = "serverfixes.forgescale.";
        String tag = "wanted";
        Predicate<String> byText = value -> value.equals(tag);
        var nbt = new CompoundTag();
        Predicate<String> byNbt = value -> nbt.m_128441_(value);
        var location = new ResourceLocation("test", "predicate");
        Predicate<String> byPredicate = value -> location.toString().equals(value);
        if (!ParallelSelect.readOnly(byText.getClass(), here)) throw new AssertionError("Plain filter rejected");
        if (ParallelSelect.readOnly(byNbt.getClass(), here)) throw new AssertionError("nbt filter accepted");
        if (ParallelSelect.readOnly(byPredicate.getClass(), here)) throw new AssertionError("predicate accepted");
        // Filters from mods, or anywhere but vanilla's selector package, stay serial.
        if (ParallelSelect.readOnly(byText.getClass())) throw new AssertionError("Foreign filter accepted");
    }

    private static void order() {
        var workers = new ForkJoinPool(6);
        var values = IntStream.range(0, 5000).boxed().toList();
        Set<String> threads = ConcurrentHashMap.newKeySet();
        var serialOnly = new ArrayList<Integer>();
        var caller = Thread.currentThread();
        Predicate<Integer> filter = value -> {
            threads.add(Thread.currentThread().getName());
            if (value % 100 == 0 && Thread.currentThread() == caller) serialOnly.add(value);
            return value % 7 == 0 || value % 100 == 0;
        };
        for (int run = 0; run < 50; run++) {
            serialOnly.clear();
            var matched = new ArrayList<Integer>();
            ParallelSelect.filter(workers, values, filter, value -> value % 100 == 0, matched);
            var expected = values.stream().filter(v -> v % 7 == 0 || v % 100 == 0).toList();
            if (!matched.equals(expected)) throw new AssertionError("Result differs from serial at run " + run);
            if (serialOnly.size() != 50) throw new AssertionError("Kept values left the caller: " + serialOnly.size());
        }
        if (threads.size() < 2) throw new AssertionError("Nothing ran in parallel");
        var failing = new ArrayList<Integer>();
        try {
            ParallelSelect.filter(workers, values, value -> { throw new IllegalStateException("boom"); },
                value -> false, failing);
            throw new AssertionError("Failure swallowed");
        } catch (IllegalStateException expected) {
            if (!failing.isEmpty()) throw new AssertionError("Partial result");
        }
        workers.shutdown();
    }

    private static void link() throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleParallelSelectTest.class.getResourceAsStream("/coremods/parallel_select.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hook = initializeCoreMod().forgescale_parallel_select");
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("hook.target.class")).accept(owner, 0);
        String name = (String) engine.eval("hook.target.methodName");
        String desc = (String) engine.eval("hook.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("hook.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        writer.toByteArray();
    }
}
