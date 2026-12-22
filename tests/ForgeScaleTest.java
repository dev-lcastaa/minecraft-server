package serverfixes.forgescale;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.StringRange;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import javax.script.ScriptEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.CubicSpline;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions.Spline;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

public class ForgeScaleTest {
    private static void checkPipeline(ScriptEngine engine) throws Exception {
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/chunk_pipeline.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        checkHooks(engine, Map.of("full", List.of("begin", "full", "full", "full"),
                "dependencies", List.of("begin", "observe", "dispatch", "tag", "select"), "read", List.of("begin", "observe"),
                "publish", List.of("dispatch"), "generate", List.of("begin", "generate")));
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/structure_heights.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        checkHooks(engine, Map.of("structure_corners", List.of("corners"),
            "jigsaw_heights", List.of("prepare", "height", "height")));
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/noise.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        var noise = checkHooks(engine, Map.of("noise_chunk", List.of("wrap", "wrap"),
            "router", java.util.Collections.nCopies(15, "map"), "spline_coordinate", List.of("map"),
            "spline", List.of("coordinates"), "spline_children", List.of("children"),
            "binary", List.of("map", "map"), "marker", List.of("map"), "clamp", List.of("map"),
            "holder", List.of("map"), "base_height", List.of("key", "lookup", "store")));
        checkHeightCache();
        checkNoiseGraph(noise);
        if (StructureHeights.corners(null, 0, 1, 0, 1) != null
                || StructureHeights.prepare(null, false, null, null, null) != null)
            throw new AssertionError("Disabled structure hook changed vanilla path");
        checkPipelineTiming();
        checkWorldgenDispatch();
    }

    private static Map<String, ClassNode> checkHooks(ScriptEngine engine, Map<String, List<String>> expected) throws Exception {
        var transformed = new java.util.HashMap<String, ClassNode>();
        for (var entry : expected.entrySet()) {
            engine.eval("var pipeline = initializeCoreMod().forgescale_" + entry.getKey());
            var owner = new ClassNode();
            new ClassReader((String) engine.eval("pipeline.target.class")).accept(owner, 0);
            String name = (String) engine.eval("pipeline.target.methodName");
            String desc = (String) engine.eval("pipeline.target.methodDesc");
            var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                .findFirst().orElseThrow();
            engine.put("method", method);
            engine.eval("pipeline.transformer(method)");
            transformed.put(owner.name.replace('/', '.'), owner);
            new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
            var calls = Arrays.stream(method.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
                .map(MethodInsnNode.class::cast).filter(c -> c.owner.startsWith("serverfixes/forgescale/"))
                .map(c -> c.name).toList();
            if (!calls.equals(entry.getValue())) throw new AssertionError(name + calls);
            if (entry.getKey().equals("structure_corners") || entry.getKey().equals("jigsaw_heights")
                    || entry.getKey().equals("dependencies") || entry.getKey().equals("base_height")
                    || entry.getKey().equals("noise_chunk") || entry.getKey().equals("router")) {
                var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
                owner.accept(writer);
                byte[] bytes = writer.toByteArray();
                new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
                    void verify() {
                        defineClass(null, bytes, 0, bytes.length).getDeclaredMethods();
                    }
                }.verify();
            }
        }
        return transformed;
    }

    private static void checkHeightCache() throws Exception {
        var bounds = LevelHeightAccessor.m_186487_(-64, 384);
        var state = allocate(RandomState.class);
        var surface = Heightmap.Types.WORLD_SURFACE_WG;
        if (HeightCache.key(null, -17, 11, surface, bounds, state) != null)
            throw new AssertionError("Cache enabled before start");
        System.setProperty("forgescale.heightCache", "true");
        HeightCache.start();
        try {
            var key = HeightCache.key(null, -17, 11, surface, bounds, state);
            HeightCache.store(-42, key);
            if (HeightCache.lookup(key) != null) throw new AssertionError("Missing sampled verification");
            HeightCache.store(-42, key);
            if (HeightCache.lookup(HeightCache.key(null, -17, 11, surface, bounds, state)) != -42
                    || HeightCache.lookup(HeightCache.key(null, 11, -17, surface, bounds, state)) != null
                    || HeightCache.lookup(HeightCache.key(null, -17, 11, Heightmap.Types.OCEAN_FLOOR_WG, bounds, state)) != null
                    || HeightCache.lookup(HeightCache.key(null, -17, 11, surface, bounds, allocate(RandomState.class))) != null
                    || HeightCache.lookup(HeightCache.key(null, -17, 11, surface, LevelHeightAccessor.m_186487_(0, 256), state)) != null)
                throw new AssertionError("Height query leaked across inputs");
            for (int i = 0; i < 8192; i++) HeightCache.store(i, HeightCache.key(null, i, 0, surface, bounds, state));
            if (HeightCache.lookup(key) != null) throw new AssertionError("No height eviction");
            HeightCache.store(12, key);
            if (HeightCache.store(13, key) != 13 || HeightCache.key(null, 0, 0, surface, bounds, state) != null)
                throw new AssertionError("Cache did not shut off after a mismatch");
        } finally {
            HeightCache.stop();
            System.clearProperty("forgescale.heightCache");
        }
    }

    private static void checkNoiseGraph(Map<String, ClassNode> transformed) throws Exception {
        // Vanilla codec registration needs a live Forge registry. Isolate the arithmetic and mapping methods.
        var loader = new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.startsWith("net.minecraft.world.level.levelgen.DensityFunction")
                        && !name.startsWith("net.minecraft.util.CubicSpline")
                        && !name.equals(NoiseRouter.class.getName()) && !name.startsWith(NoiseGraph.class.getName())
                        && !name.equals(NoiseFixture.class.getName()) && !name.equals(Axis.class.getName()))
                    return super.loadClass(name, resolve);
                var loaded = findLoadedClass(name);
                if (loaded != null) return loaded;
                var node = transformed.get(name);
                if (node == null) {
                    node = new ClassNode();
                    try {
                        new ClassReader(name).accept(node, 0);
                    } catch (IOException error) {
                        throw new ClassNotFoundException(name, error);
                    }
                }
                if (name.startsWith("net.minecraft.world.level.levelgen.")) node.methods.removeIf(m -> m.name.equals("<clinit>"));
                var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
                node.accept(writer);
                var bytes = writer.toByteArray();
                var type = defineClass(name, bytes, 0, bytes.length);
                if (resolve) resolveClass(type);
                return type;
            }
        };
        loader.loadClass(NoiseFixture.class.getName()).getMethod("run").invoke(null);
    }

    public record Axis(int offset) implements DensityFunction.SimpleFunction {
        public double m_207386_(DensityFunction.FunctionContext context) { return (context.m_207115_() + offset) / 64.0; }
        public double m_207402_() { return -1000; }
        public double m_207401_() { return 1000; }
        public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() {
            throw new UnsupportedOperationException();
        }
    }

    public static class NoiseFixture {
        public static void run() {
            var count = new AtomicInteger();
            DensityFunction.Visitor visitor = input -> {
                count.incrementAndGet();
                return input instanceof Axis axis ? new Axis(axis.offset() + 1) : input;
            };
            var axis = new Axis(-2);
            var coordinate = new Spline.Coordinate(new Holder.Direct<>(axis));
            var leaf = CubicSpline.<Spline.Point, Spline.Coordinate>m_184252_(coordinate)
                .m_184298_(-1, 2, 0.2f).m_184298_(1, -1, 0.5f).m_184297_();
            var s = new Spline(CubicSpline.<Spline.Point, Spline.Coordinate>m_184252_(coordinate)
                .m_216117_(-1, leaf).m_216117_(1, leaf).m_184297_());
            var router = new NoiseRouter(s, s, s, s, s, s, s, s, s, s, s, s, s, s, s);
            if (NoiseGraph.wrap(visitor) != visitor) throw new AssertionError("Inactive noise graph");
            var original = router.m_224412_(visitor).f_209391_();
            int before = count.getAndSet(0);
            System.setProperty("forgescale.noiseGraph", "true");
            NoiseGraph.start();
            try {
                var traversal = NoiseGraph.wrap(visitor);
                var mapped = router.m_224412_(traversal).f_209391_();
                if (count.get() >= before || count.get() != 2 || NoiseGraph.map(s, traversal) != mapped
                        || NoiseGraph.map(new Axis(-2), traversal) == NoiseGraph.map(axis, traversal)
                        || NoiseGraph.map(s, NoiseGraph.wrap(visitor)) == mapped)
                    throw new AssertionError("Shared a binding across visits or lost identity reuse");
                for (int x = -128; x <= 128; x++) {
                    var point = new DensityFunction.SinglePointContext(x, 0, -x);
                    if (Double.doubleToLongBits(original.m_207386_(point)) != Double.doubleToLongBits(mapped.m_207386_(point)))
                        throw new AssertionError("Spline changed at " + x);
                }
                System.out.println("Shared spline visitor calls: " + before + " -> 2");
            } finally {
                NoiseGraph.stop();
                System.clearProperty("forgescale.noiseGraph");
            }
        }
    }

    private static void checkWorldgenDispatch() throws Exception {
        var mailbox = new ArrayList<Runnable>();
        Executor vanilla = mailbox::add;
        if (WorldgenDispatcher.select(vanilla, null, null, null, null) != vanilla)
            throw new AssertionError("Disabled dispatcher changed executor");
        var trace = ChunkPipeline.start();
        var started = new CountDownLatch(2);
        var release = new CompletableFuture<Void>();
        var admitted = new AtomicInteger();
        try (var pool = new ChunkWorkers(2, 2, "worldgen")) {
            var dispatcher = new WorldgenDispatcher(pool);
            var unloaded = new CompletableFuture<Either<List<ChunkAccess>, ChunkHolder.ChunkLoadingFailure>>();
            var unavailable = unloaded.thenComposeAsync(CompletableFuture::completedFuture,
                dispatcher.ready(vanilla, unloaded, null, false, admitted));
            unloaded.complete(Either.right(ChunkHolder.ChunkLoadingFailure.f_140101_));
            if (mailbox.size() != 1 || unavailable.isDone()) throw new AssertionError("Unloaded chunk rerouted");
            mailbox.remove(0).run();
            if (unavailable.join() != unloaded.join()) throw new AssertionError("Changed unloaded result");
            long before = ChunkPipeline.worldgenTime();
            var tasks = new ArrayList<CompletableFuture<Integer>>();
            for (int i = 0; i < 3; i++) {
                var dependencies = new CompletableFuture<Either<List<ChunkAccess>, ChunkHolder.ChunkLoadingFailure>>();
                // The uninitialized fixture has null parent status outside Forge registry bootstrap.
                var executor = dispatcher.ready(vanilla, dependencies, null, false, admitted);
                int index = i;
                var task = dependencies.thenComposeAsync(result -> {
                    started.countDown();
                    release.join();
                    return CompletableFuture.completedFuture(index);
                }, executor);
                if (task.isDone() || admitted.get() != i) throw new AssertionError("Ran before dependencies");
                dependencies.complete(Either.left(List.of(allocate(ProtoChunk.class))));
                tasks.add(task);
            }
            if (!started.await(5, TimeUnit.SECONDS) || mailbox.size() != 1 || admitted.get() != 2
                    || trace.timing("worldgenRun").drain().peak() != 2 || ChunkPipeline.worldgenTime() <= before
                    || ChunkPipeline.workerTime() != 0)
                throw new AssertionError("Expected two concurrent stages and one vanilla overflow");
            pool.close();
            release.complete(null);
            mailbox.remove(0).run();
            for (int i = 0; i < 3; i++)
                if (tasks.get(i).get(5, TimeUnit.SECONDS) != i) throw new AssertionError("Lost stage result");
            var failed = new CompletableFuture<Either<List<ChunkAccess>, ChunkHolder.ChunkLoadingFailure>>();
            var chained = failed.thenComposeAsync(CompletableFuture::completedFuture,
                dispatcher.ready(vanilla, failed, null, false, admitted));
            failed.completeExceptionally(new IllegalStateException("dependency failed"));
            if (!chained.isCompletedExceptionally() || !mailbox.isEmpty() || admitted.get() != 2)
                throw new AssertionError("Failed dependencies dispatched");
        } finally {
            release.complete(null);
            ChunkPipeline.stop();
        }
    }

    private static void checkPipelineTiming() {
        System.setProperty("forgescale.chunkTrace", "true");
        var trace = ChunkPipeline.start();
        var work = new ArrayList<Runnable>();
        Executor vanilla = work::add;
        var worker = ChunkPipeline.dispatch(vanilla, "worker");
        var result = CompletableFuture.supplyAsync(() -> 42, worker);
        ChunkPipeline.observe(result, ChunkPipeline.begin(), "full");
        if (result.isDone() || trace.timing("workerQueue").drain().active() != 1
                || trace.timing("full").drain().active() != 1) throw new AssertionError("Bypassed vanilla queue");
        long before = ChunkPipeline.workerTime();
        work.remove(0).run();
        if (result.join() != 42 || ChunkPipeline.workerTime() <= before
                || trace.timing("workerQueue").drain().completed() != 1
                || trace.timing("workerRun").drain().completed() != 1
                || trace.timing("full").drain().completed() != 1) throw new AssertionError("Lost stage completion");
        var cancelled = new CompletableFuture<>();
        ChunkPipeline.observe(cancelled, ChunkPipeline.begin(), "full");
        cancelled.cancel(false);
        ChunkPipeline.observe(CompletableFuture.completedFuture(com.mojang.datafixers.util.Either.right("unloaded")),
            ChunkPipeline.begin(), "full");
        if (!cancelled.isCancelled() || trace.timing("full").drain().failed() != 2)
            throw new AssertionError("Unloaded or cancelled chunk counted as ready");
        try {
            ChunkPipeline.dispatch(task -> { throw new RejectedExecutionException(); }, "worker").execute(() -> {});
            throw new AssertionError("Rejection lost");
        } catch (RejectedExecutionException expected) {
            var sample = trace.timing("workerQueue").drain();
            if (sample.active() != 0 || sample.failed() != 1) throw new AssertionError(sample);
        }
        ChunkPipeline.stop();
        if (ChunkPipeline.dispatch(vanilla, "worker") != vanilla) throw new AssertionError("Inactive wrapper");
    }

    private static void checkTerrainHooks(ScriptEngine engine) throws Exception {
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/chunk_workers.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        var owner = new ClassNode();
        new ClassReader("net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator").accept(owner, 0);
        for (String key : List.of("biomes", "noise")) {
            engine.eval("var terrain = initializeCoreMod().forgescale_" + key);
            String name = (String) engine.eval("terrain.target.methodName");
            String desc = (String) engine.eval("terrain.target.methodDesc");
            var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                .findFirst().orElseThrow();
            engine.put("method", method);
            engine.eval("terrain.transformer(method)");
            new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
            var calls = Arrays.stream(method.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
                .map(MethodInsnNode.class::cast).filter(c -> c.owner.equals("serverfixes/forgescale/ChunkWorkers")
                    || c.owner.equals("java/util/concurrent/CompletableFuture") || c.name.equals("m_62981_"))
                .map(c -> c.name).toList();
            var expected = key.equals("noise")
                ? List.of("completedFuture", "m_62981_", "route", "supplyAsync", "route", "whenCompleteAsync")
                : List.of("route", "supplyAsync");
            if (!calls.equals(expected)) throw new AssertionError(calls);
        }
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] bytes = writer.toByteArray();
        new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            void verify() {
                defineClass(null, bytes, 0, bytes.length).getDeclaredMethods();
            }
        }.verify();
        Executor vanilla = Runnable::run;
        if (ChunkWorkers.tag(vanilla, null, null) != vanilla || ChunkWorkers.route(vanilla, vanilla, null, false) != vanilla)
            throw new AssertionError("Unmarked or disabled executor was rerouted");
        var chunk = allocate(ProtoChunk.class);
        System.setProperty("forgescale.parallelChunks", "true");
        var trace = ChunkPipeline.start();
        var source = new ChunkWorkers.Source(ChunkWorkers.start(), vanilla, true);
        try {
            Executor supplier = ChunkWorkers.route(vanilla, source, chunk, false);
            Executor release = ChunkWorkers.route(source, source, chunk, true);
            Thread caller = Thread.currentThread();
            var result = CompletableFuture.supplyAsync(() -> {
                if (Thread.currentThread() == caller) throw new AssertionError("Supplier ran inline");
                return chunk;
            }, supplier).whenCompleteAsync((value, error) -> {
                if (Thread.currentThread() == caller) throw new AssertionError("Release ran inline");
            }, release);
            if (result.get(5, TimeUnit.SECONDS) != chunk || trace.timing("terrainQueue").drain().completed() != 2)
                throw new AssertionError("Incomplete terrain dispatch");
            if (ChunkWorkers.route(vanilla, vanilla, chunk, false) != vanilla)
                throw new AssertionError("External generator invocation rerouted");
        } finally {
            ChunkWorkers.stop();
            ChunkPipeline.stop();
            System.clearProperty("forgescale.parallelChunks");
        }
        if (ChunkWorkers.route(vanilla, source, chunk, false) != vanilla)
            throw new AssertionError("Stale generator source accepted");
    }

    private record Pair(int x, int z) {}

    private static void offsets(JsonElement node, Set<Pair> result) throws IOException {
        if (node.isJsonArray()) {
            for (var child : node.getAsJsonArray()) offsets(child, result);
            return;
        }
        if (!node.isJsonObject()) return;
        var obj = node.getAsJsonObject();
        if (obj.has("condition")) {
            switch (obj.get("condition").getAsString()) {
                case "minecraft:reference" -> {
                    String[] id = obj.get("name").getAsString().split(":");
                    String path = "/data/" + id[0] + "/predicates/" + id[1] + ".json";
                    try (var input = ForgeScaleTest.class.getResourceAsStream(path)) {
                        if (input == null) throw new AssertionError("Missing " + path);
                        offsets(JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)), result);
                    }
                }
                case "minecraft:location_check" -> result.add(new Pair(
                    obj.has("offsetX") ? obj.get("offsetX").getAsInt() : 0,
                    obj.has("offsetZ") ? obj.get("offsetZ").getAsInt() : 0));
            }
        }
        for (var child : obj.entrySet()) offsets(child.getValue(), result);
    }

    private static void checkPredicates(ScriptEngine engine) throws Exception {
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/loaded_predicates.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var guard = initializeCoreMod().forgescale_loaded_predicates");
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("guard.target.class")).accept(owner, 0);
        String name = (String) engine.eval("guard.target.methodName");
        String desc = (String) engine.eval("guard.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("guard.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        var calls = Arrays.stream(method.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
            .map(MethodInsnNode.class::cast).map(c -> c.name).toList();
        if (!calls.equals(List.of("getSource", "m_107001_", "allow", "m_137104_"))) throw new AssertionError(calls);
        var other = ResourceLocation.parse("dynamiclights:world/place_light/pos_blocked");
        if (!LoadedPredicates.allow(new CommandContext<>(null, "", Map.of("predicate", new ParsedArgument<>(0, 0, other)),
                null, null, List.of(), StringRange.at(0), null, null, false)))
            throw new AssertionError("Unrelated predicate intercepted");

        var reads = new HashSet<Pair>();
        var root = new com.google.gson.JsonObject();
        root.addProperty("condition", "minecraft:reference");
        root.addProperty("name", LoadedPredicates.LIGHT_PLACEMENT.toString());
        offsets(root, reads);
        for (int x = -16; x < 16; x++) {
            for (int z = -16; z < 16; z++) {
                var required = new HashSet<Pair>();
                for (var offset : reads) required.add(new Pair((x + offset.x()) >> 4, (z + offset.z()) >> 4));
                var visited = new HashSet<Pair>();
                if (!LoadedPredicates.ready(x + 0.5, z + 0.5, (cx, cz) -> visited.add(new Pair(cx, cz)))
                        || !visited.equals(required)) throw new AssertionError("Incorrect footprint at " + x + "," + z);
                for (var missing : required)
                    if (LoadedPredicates.ready(x + 0.5, z + 0.5, (cx, cz) -> cx != missing.x() || cz != missing.z()))
                        throw new AssertionError("Placement allowed with missing chunk " + missing);
            }
        }
    }

    private static void checkQuery(ScriptEngine engine, String key) throws Exception {
        engine.eval("var q = initializeCoreMod()." + key);
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("q.target.class")).accept(owner, 0);
        String name = (String) engine.eval("q.target.methodName");
        String desc = (String) engine.eval("q.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("q.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        var calls = Arrays.stream(method.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
            .map(MethodInsnNode.class::cast).filter(c -> c.owner.equals("serverfixes/forgescale/LoadedQueries"))
            .map(c -> c.name).toList();
        if (!calls.equals(List.of("clip", "repeat", "repeat", "repeat"))) throw new AssertionError(calls);
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] bytes = writer.toByteArray();
        new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            void verify() {
                defineClass(null, bytes, 0, bytes.length).getDeclaredMethods();
            }
        }.verify();
    }

    // ClipContext's constructor needs a live item registry. Supply only geometry for vanilla traversal.
    private static final class TestRay extends ClipContext {
        private TestRay() { super(null, null, null, null, null); }
        @Override public Vec3 m_45702_() { return new Vec3(-1.5, 70.5, 0.5); }
        @Override public Vec3 m_45693_() { return new Vec3(60.5, 70.5, 0.5); }
        @Override public VoxelShape m_45694_(BlockState block, BlockGetter view, BlockPos pos) {
            return Shapes.m_83040_();
        }
        @Override public VoxelShape m_45698_(FluidState fluid, BlockGetter view, BlockPos pos) {
            return pos.m_123341_() == 2 ? Shapes.m_83144_() : Shapes.m_83040_();
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((sun.misc.Unsafe) field.get(null)).allocateInstance(type));
    }

    private static void checkMissingChunk() throws Exception {
        var ray = allocate(TestRay.class);
        var loaded = new BlockGetter() {
            public BlockState m_8055_(BlockPos pos) { return null; }
            public FluidState m_6425_(BlockPos pos) { return null; }
            public net.minecraft.world.level.block.entity.BlockEntity m_7702_(BlockPos pos) { return null; }
            public int m_141928_() { return 384; }
            public int m_141937_() { return -64; }
        };
        var visited = new ArrayList<Integer>();
        var view = new LoadedQueries(EmptyBlockGetter.INSTANCE, (x, z) -> {
            visited.add(x);
            return x == -1 ? loaded : null;
        });
        if (view.trace(ray, true) != null || !visited.equals(List.of(-1, 0)))
            throw new AssertionError("Ray traversed unknown terrain: " + visited);
        visited.clear();
        var available = new LoadedQueries(EmptyBlockGetter.INSTANCE, (x, z) -> {
            visited.add(x);
            return x <= 0 ? loaded : null;
        });
        var hit = available.trace(ray, false);
        if (hit == null || hit.m_82425_().m_123341_() != 2 || !visited.equals(List.of(-1, 0)))
            throw new AssertionError("Loaded hit lost or read beyond hit: " + visited);
    }

    public static void main(String[] args) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/save.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hook = initializeCoreMod().forgescale_save");
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("hook.target.class")).accept(owner, 0);
        String name = (String) engine.eval("hook.target.methodName");
        String desc = (String) engine.eval("hook.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("hook.transformer(method)");
        if (Arrays.stream(method.instructions.toArray()).noneMatch(i -> i instanceof MethodInsnNode call
                && call.owner.equals("serverfixes/forgescale/LevelSave") && call.name.equals("write")))
            throw new AssertionError("Save hook missing");

        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/chunk_wait.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var waitHook = initializeCoreMod().forgescale_chunk_wait");
        var cache = new ClassNode();
        new ClassReader((String) engine.eval("waitHook.target.class")).accept(cache, 0);
        String waitName = (String) engine.eval("waitHook.target.methodName");
        String waitDesc = (String) engine.eval("waitHook.target.methodDesc");
        var lookup = cache.methods.stream().filter(m -> m.name.equals(waitName) && m.desc.equals(waitDesc))
            .findFirst().orElseThrow();
        engine.put("lookup", lookup);
        engine.eval("waitHook.transformer(lookup)");
        new Analyzer<>(new BasicVerifier()).analyze(cache.name, lookup);
        var calls = Arrays.stream(lookup.instructions.toArray())
            .filter(MethodInsnNode.class::isInstance).map(MethodInsnNode.class::cast)
            .map(call -> call.name).toList();
        int wait = calls.indexOf("m_18701_");
        if (wait <= 0 || !calls.get(wait - 1).equals("nanoTime") || !calls.get(wait + 1).equals("record")
                || !calls.get(wait + 2).equals("join")) throw new AssertionError(calls);

        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/loaded_queries.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        checkQuery(engine, "forgescale_scp151");
        checkQuery(engine, "forgescale_waystone");
        checkMissingChunk();
        checkPredicates(engine);
        checkPipeline(engine);
        checkTerrainHooks(engine);

        File file = Path.of(args[0], "level.dat").toFile();
        var tag = new CompoundTag();
        System.setProperty("forgescale.parallelSave", "true");
        for (int size : new int[]{0, 65535, 65536, 65537, 2_000_000}) {
            byte[] payload = new byte[size];
            new Random(42).nextBytes(payload);
            tag.m_128382_("payload", payload);
            LevelSave.write(tag, file);
            if (!tag.equals(NbtIo.m_128937_(file))) throw new AssertionError("Corrupt save: " + size);
        }
        Thread caller = Thread.currentThread();
        try {
            LevelSave.encode(tag, new OutputStream() {
                @Override public void write(int b) throws IOException {
                    if (Thread.currentThread() != caller) throw new IOException("worker disk failure");
                }
            });
            throw new AssertionError("Worker failure lost");
        } catch (IOException expected) {
            if (!"worker disk failure".equals(expected.getMessage())) throw expected;
        }

        if (args.length > 1) {
            var world = new CompoundTag();
            for (int i = 0; i < 40000; i++)
                world.m_128359_("key_" + i, "minecraft:worldgen/structure/fixture_" + (i % 317));
            long[][] samples = new long[2][15];
            for (int i = -5; i < 15; i++) {
                for (int mode = 0; mode < 2; mode++) {
                    System.setProperty("forgescale.parallelSave", Boolean.toString(mode == 1));
                    long start = System.nanoTime();
                    LevelSave.write(world, file);
                    if (i >= 0) samples[mode][i] = System.nanoTime() - start;
                    if (!world.equals(NbtIo.m_128937_(file))) throw new AssertionError("Benchmark save");
                }
            }
            for (long[] times : samples) Arrays.sort(times);
            System.out.printf("Synthetic save median: vanilla %.2f ms, pipeline %.2f ms%n",
                samples[0][7] / 1e6, samples[1][7] / 1e6);
        }
    }
}
