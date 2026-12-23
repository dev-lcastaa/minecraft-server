package serverfixes.forgescale;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.StringRange;
import it.unimi.dsi.fastutil.longs.Long2IntFunction;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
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
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

public class ForgeScaleTest {
    private static void checkPipeline(ScriptEngine engine, boolean benchmark) throws Exception {
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/chunk_pipeline.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        checkHooks(engine, Map.of("full", List.of("begin", "full", "directLoad", "full", "full"),
                "dependencies", List.of("begin", "observe", "route", "dispatch", "tag", "select"),
                "lane_drain", List.of("busy"), "read", List.of("begin", "observe"),
                "publish", List.of("dispatch"), "generate", List.of("begin", "generate")));
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/structure_heights.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        checkHooks(engine, Map.of("structure_corners", List.of("corners"),
            "flat_corners", List.of("flatCorners"), "grid", List.of("grid", "gridHeight"),
            "spawner", List.of("spawnerColumn"), "deep_spawner", List.of("spawnerColumn"),
            "portal_columns", List.of("columns"),
            "jigsaw_heights", List.of("prepare", "height", "height")));
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/noise.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        var noise = checkHooks(engine, Map.of("noise_chunk", List.of("create", "wrap", "wrap"),
            "biome_graph", List.of("biome", "map", "map", "map", "map", "map", "map"),
            "router", java.util.Collections.nCopies(15, "map"), "spline_coordinate", List.of("map"),
            "spline", List.of("coordinates"),
            "binary", List.of("map", "map"), "marker", List.of("map"), "clamp", List.of("map"),
            "holder", List.of("map"), "base_height", List.of("key", "lookup", "store")));
        noise.putAll(checkHooks(engine, Map.of("spline_children", List.of("children"))));
        noise.putAll(checkHooks(engine, Map.of("column_noise", List.of("sample"))));
        checkHooks(engine, Map.of("spread", List.of("fluid"), "lava", List.of("fluid")));
        noise.putAll(checkHooks(engine, Map.of("blend", List.of("blend"))));
        checkHooks(engine, Map.of("slice", List.of("beginSlice")));
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/terrain_math.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        var math = checkHooks(engine, Map.of("perlin", List.of("dot"), "interval", List.of("interval"), "wrap", List.of(),
            "aquifer", List.of("cell", "cell", "cell", "nearest"), "grid_x", List.of("cell"),
            "grid_y", List.of("cell"), "grid_z", List.of("cell")));
        System.setProperty("forgescale.terrainMath", "true");
        System.setProperty("forgescale.aquiferSearch", "true");
        System.setProperty("forgescale.fastWrap", "true");
        System.setProperty("forgescale.aquiferIndices", "true");
        checkWrap(math.get("net.minecraft.world.level.levelgen.synth.PerlinNoise"));
        checkAquifer(math.get("net.minecraft.world.level.levelgen.Aquifer$NoiseBasedAquifer"), benchmark);
        checkSurfaces(benchmark);
        checkTerrainMath(math.get(ImprovedNoise.class.getName()),
            math.get("net.minecraft.world.level.levelgen.synth.PerlinNoise"), benchmark);
        checkHeightCache();
        checkNoiseGraph(noise, benchmark);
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
            String target = (String) engine.eval("pipeline.target.class");
            var owner = transformed.get(target);
            if (owner == null) {
                owner = new ClassNode();
                new ClassReader(target).accept(owner, 0);
                transformed.put(target, owner);
            }
            String name = (String) engine.eval("pipeline.target.methodName");
            String desc = (String) engine.eval("pipeline.target.methodDesc");
            var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                .findFirst().orElseThrow();
            engine.put("method", method);
            engine.eval("pipeline.transformer(method)");
            new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
            var calls = Arrays.stream(method.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
                .map(MethodInsnNode.class::cast).filter(c -> c.owner.startsWith("serverfixes/forgescale/"))
                .map(c -> c.name).toList();
            if (!calls.equals(entry.getValue())) throw new AssertionError(name + calls);
            if (entry.getKey().equals("structure_corners") || entry.getKey().equals("jigsaw_heights")
                    || Set.of("flat_corners", "grid", "spawner", "deep_spawner", "full").contains(entry.getKey())
                    || entry.getKey().equals("portal_columns")
                    || entry.getKey().equals("dependencies") || entry.getKey().equals("lane_drain") || entry.getKey().equals("base_height")
                    || entry.getKey().equals("noise_chunk") || entry.getKey().equals("router")
                    || entry.getKey().equals("biome_graph") || entry.getKey().equals("aquifer")
                    || entry.getKey().equals("interval") || entry.getKey().equals("level_random")
                    || entry.getKey().equals("column_noise") || entry.getKey().equals("slice")
                    || entry.getKey().equals("blend") || entry.getKey().equals("spread")
                    || entry.getKey().equals("lava")) {
                var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
                owner.accept(writer);
                byte[] bytes = writer.toByteArray();
                new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
                    void verify() throws IOException {
                        // The provider codecs use protected access within the same runtime package.
                        if (entry.getKey().endsWith("spawner")) {
                            String pkg = target.substring(0, target.lastIndexOf('.') + 1);
                            for (String base : List.of("UniformHeightProvider", "BelowSurfaceHeightProvider")) {
                                try (var input = getResourceAsStream((pkg + base).replace('.', '/') + ".class")) {
                                    byte[] parent = input.readAllBytes();
                                    defineClass(pkg + base, parent, 0, parent.length);
                                }
                            }
                        }
                        defineClass(null, bytes, 0, bytes.length).getDeclaredMethods();
                    }
                }.verify();
            }
        }
        return transformed;
    }

    public static void verifyCell(long[] locations, int index, long position) {
        if (locations[index] != position) throw new AssertionError("Wrong fluid cache slot " + index);
    }

    private static void checkAquifer(ClassNode owner, boolean benchmark) throws Exception {
        // Run the real transformed nearest-three loop without bootstrapping the Forge block registry.
        var method = owner.methods.stream().filter(m -> m.name.equals("m_207104_")).findFirst().orElseThrow();
        var code = method.instructions;
        var start = Arrays.stream(code.toArray()).filter(n -> n.getOpcode() == Opcodes.DLOAD).findFirst().orElseThrow();
        var end = Arrays.stream(code.toArray()).filter(n -> n.getOpcode() == Opcodes.ARETURN).skip(1).findFirst().orElseThrow();
        while (start != end) {
            var next = start.getNext();
            code.remove(start);
            start = next;
        }
        code.remove(end);
        var checks = new InsnList();
        checks.add(new InsnNode(Opcodes.LCONST_0));
        int rank = 0;
        FieldInsnNode first = null;
        for (var node : code.toArray()) {
            if (!(node instanceof FieldInsnNode field) || !field.name.equals("AQUIFER_INDICES")) continue;
            if (first == null) first = field;
            var cache = node.getNext();
            while (cache.getOpcode() != Opcodes.GETFIELD) cache = cache.getNext();
            var index = (VarInsnNode) cache.getNext();
            checks.add(new VarInsnNode(Opcodes.ALOAD, 0));
            checks.add(new FieldInsnNode(Opcodes.GETFIELD, owner.name, "f_157999_", "[J"));
            checks.add(new VarInsnNode(Opcodes.ILOAD, index.var));
            checks.add(new VarInsnNode(Opcodes.LLOAD, 14 + 2 * rank));
            checks.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "serverfixes/forgescale/ForgeScaleTest",
                "verifyCell", "([JIJ)V", false));
            checks.add(new VarInsnNode(Opcodes.ILOAD, 11 + rank));
            checks.add(new IntInsnNode(Opcodes.BIPUSH, 10));
            checks.add(new InsnNode(Opcodes.ISHL));
            checks.add(new VarInsnNode(Opcodes.ILOAD, index.var));
            checks.add(new InsnNode(Opcodes.IOR));
            checks.add(new InsnNode(Opcodes.I2L));
            checks.add(new IntInsnNode(Opcodes.BIPUSH, 21 * rank++));
            checks.add(new InsnNode(Opcodes.LSHL));
            checks.add(new InsnNode(Opcodes.LOR));
        }
        if (rank != 3) throw new AssertionError("Missing aquifer lookup");
        checks.add(new InsnNode(Opcodes.LRETURN));
        code.insertBefore(first, checks);
        while (code.getLast() != first) code.remove(code.getLast());
        code.remove(first);
        method.desc = method.desc.substring(0, method.desc.indexOf(')') + 1) + "J";
        method.localVariables = null;
        var reference = new MethodNode(method.access, "reference", method.desc, null, null);
        method.accept(reference);
        for (var node : reference.instructions.toArray())
            if (node instanceof FieldInsnNode f && f.name.equals("AQUIFER_SEARCH"))
                reference.instructions.set(f, new InsnNode(Opcodes.ICONST_0));
        owner.methods.add(reference);
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        var type = new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            Class<?> load() {
                var bytes = writer.toByteArray();
                return defineClass(null, bytes, 0, bytes.length);
            }
        }.load();
        var aquifer = allocate(type);
        long[] locations = new long[6 * 6 * 6];
        for (var field : type.getDeclaredFields()) {
            if (field.getName().equals("f_157999_")) {
                field.setAccessible(true);
                field.set(aquifer, locations);
            } else if (field.getName().matches("f_15800[2-6]_")) {
                field.setAccessible(true);
                field.setInt(aquifer, field.getName().matches("f_15800[56]_") ? 6 : -3);
            }
        }
        var sample = type.getDeclaredMethod("m_207104_", DensityFunction.FunctionContext.class, double.class);
        sample.setAccessible(true);
        var baseline = type.getDeclaredMethod("reference", DensityFunction.FunctionContext.class, double.class);
        baseline.setAccessible(true);
        var points = new ArrayList<DensityFunction.FunctionContext>();
        Arrays.fill(locations, Long.MAX_VALUE);
        if (TerrainMath.nearest(locations, 129, 6, 6, 0, 0, 0) != -1 ||
                TerrainMath.nearest(new long[1025], 129, 6, 6, 0, 0, 0) != -1)
            throw new AssertionError("Cold or oversized grid did not fall back");
        // Every candidate tied: the last three X/Y/Z visits must win, even on a rectangular grid.
        long[] tied = new long[1024];
        long result = TerrainMath.nearest(tied, 998, 4, 5, 0, 0, 0);
        if (result != (1023L | 1019L << 21 | 1003L << 42))
            throw new AssertionError("Tie ordering or packed slot width");
        tied[1023] = Long.MAX_VALUE;
        if (TerrainMath.nearest(tied, 998, 4, 5, 0, 0, 0) != -1)
            throw new AssertionError("Cold final cell did not return to vanilla");
        var random = new Random(42);
        for (int pass = 0; pass < 2; pass++) {
            int i = 0;
            for (int y = -3; y < 3; y++) for (int z = -3; z < 3; z++) for (int x = -3; x < 3; x++)
                locations[i++] = BlockPos.m_121882_(x * 16 + random.nextInt(pass == 0 ? 1 : 10),
                    y * 12 + random.nextInt(pass == 0 ? 1 : 9), z * 16 + random.nextInt(pass == 0 ? 1 : 10));
            for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) {
                var point = new DensityFunction.SinglePointContext(x, random.nextInt(32) - 16, z);
                if (!sample.invoke(aquifer, point, -1.0).equals(baseline.invoke(aquifer, point, -1.0)))
                    throw new AssertionError("Nearest cell or distance changed at " + point);
            }
        }
        for (int y = 15; y >= -16; y--) for (int x = -8; x < 8; x++) for (int z = -8; z < 8; z++) {
            var point = new DensityFunction.SinglePointContext(x, y, z);
            points.add(point);
            if (!sample.invoke(aquifer, point, -1.0).equals(baseline.invoke(aquifer, point, -1.0)))
                throw new AssertionError("Changed nearest cells during sweep at " + point);
        }
        if (!TerrainMath.AQUIFER_SEARCH || TerrainMath.nearest(locations, 129, 6, 6, 0, 0, 0) < 0)
            throw new AssertionError("Warm aquifer search was not exercised");
        if (benchmark) {
            var methods = List.of(MethodHandles.lookup().unreflect(baseline).bindTo(aquifer),
                MethodHandles.lookup().unreflect(sample).bindTo(aquifer));
            long[][] times = new long[2][11];
            for (int r = -8; r < 11; r++) {
                long expected = 0;
                for (int k = 0; k < 2; k++) {
                    int mode = (r + k) & 1;
                    var handle = methods.get(mode);
                    long sum = 0, begin = System.nanoTime();
                    try {
                        for (int repeat = 0; repeat < 30; repeat++)
                            for (var point : points) sum += (long) handle.invokeExact(point, -1.0);
                    } catch (Throwable failure) {
                        throw new AssertionError(failure);
                    }
                    if (r >= 0) times[mode][r] = System.nanoTime() - begin;
                    if (k == 1 && sum != expected) throw new AssertionError("Aquifer checksum");
                    expected = sum;
                }
            }
            for (var row : times) Arrays.sort(row);
            System.out.printf("Warm aquifer search median: original %.3f ms, optimized %.3f ms%n",
                times[0][5] / 1e6, times[1][5] / 1e6);
        }
    }

    public static class ColumnFixture {
        public static void run(boolean benchmark) {
            System.setProperty("forgescale.columnNoise", "true");
            System.setProperty("forgescale.fluidNoise", "true");
            System.setProperty("forgescale.startNoise", "true");
            var source = NormalNoise.m_230504_(new LegacyRandomSource(28), -4, 1, .5);
            var holder = new DensityFunction.NoiseHolder(null, source);
            for (int pass = 0; pass < 2; pass++) {
                ColumnNoise.scan(0, key -> {
                    for (double x : new double[]{-22, 0, 3.25}) {
                        for (double y : new double[]{0, 0, 1, -0.0, -0.0}) {
                            double expected = source.m_75380_(x, y, -9);
                            if (Double.doubleToRawLongBits(holder.m_224006_(x, y, -9))
                                    != Double.doubleToRawLongBits(expected)) throw new AssertionError("Column noise changed");
                        }
                    }
                    return 0;
                });
                if (ColumnNoise.drainHits() != 6) throw new AssertionError("Wrong horizontal noise reuse");
            }
            try {
                ColumnNoise.scan(0, key -> {
                    holder.m_224006_(1, 0, 1);
                    throw new IllegalStateException("scan");
                });
                throw new AssertionError("Suppressed failure");
            } catch (IllegalStateException expected) {
                if (!"scan".equals(expected.getMessage())) throw expected;
            }
            ColumnNoise.scan(0, key -> (int) holder.m_224006_(1, 0, 1));
            if (ColumnNoise.drainHits() != 0) throw new AssertionError("Failed scan leaked its cache");
            var other = NormalNoise.m_230504_(new LegacyRandomSource(29), -4, 1, .5);
            var second = new DensityFunction.NoiseHolder(null, other);
            var point = new DensityFunction.SinglePointContext(-2, -3, 4);
            var calls = new AtomicInteger();
            var function = new Probe(holder, calls);
            for (int i = 0; i < 3; i++) {
                double actual = ColumnNoise.fluid(function, point);
                if (Double.doubleToRawLongBits(actual) != Double.doubleToRawLongBits(source.m_75380_(-2, -3, 4)))
                    throw new AssertionError("Fluid noise changed");
            }
            if (calls.get() != 3 || ColumnNoise.drainFluidHits() != 2)
                throw new AssertionError("Skipped density callbacks or missed fluid samples");
            try {
                ColumnNoise.fluid(new Probe(holder, null) {
                    @Override public double m_207386_(DensityFunction.FunctionContext p) {
                        throw new IllegalStateException("fluid");
                    }
                }, point);
                throw new AssertionError("Suppressed fluid failure");
            } catch (IllegalStateException expected) {
                if (!"fluid".equals(expected.getMessage())) throw expected;
            }
            function.m_207386_(point);
            if (ColumnNoise.drainFluidHits() != 0) throw new AssertionError("Leaked fluid scope");
            try {
                ColumnNoise.runStart(() -> {
                    holder.m_224006_(-2, -3, 4);
                    ColumnNoise.runStart(() -> holder.m_224006_(-2, -3, 4));
                    if (second.m_224006_(-2, -3, 4) != other.m_75380_(-2, -3, 4))
                        throw new AssertionError("Crossed sampler identity");
                    holder.m_224006_(-2, -3, Math.nextUp(4.0));
                    throw new IllegalStateException("start");
                });
                throw new AssertionError("Suppressed start failure");
            } catch (IllegalStateException expected) {
                if (!"start".equals(expected.getMessage())) throw expected;
            }
            ColumnNoise.runStart(() -> holder.m_224006_(-2, -3, 4));
            if (ColumnNoise.drainStartHits() != 1) throw new AssertionError("Start cache isolation");
            ColumnNoise.runStart(() -> {
                for (int i = 0; i < 2048; i++) holder.m_224006_(i, 3, -4);
            });
            Runnable repeat = () -> {
                holder.m_224006_(1, 3, -4);
                holder.m_224006_(1, 3, -4);
            };
            for (int i = 0; i < 128; i++) ColumnNoise.runStart(repeat);
            if (ColumnNoise.drainBypassed() != 128 || ColumnNoise.drainStartHits() != 0)
                throw new AssertionError("Low-reuse structure cache did not pause");
            ColumnNoise.runStart(repeat);
            if (ColumnNoise.drainStartHits() != 1) throw new AssertionError("Did not resume probing");

            // Force a collision in the original direct-mapped horizontal table.
            var buckets = new DensityFunction.NoiseHolder[32];
            for (int i = 0; i <= 32; i++) {
                var noise = NormalNoise.m_230504_(new LegacyRandomSource(i), -4, 1, .5);
                int slot = System.identityHashCode(noise) & 31;
                var previous = buckets[slot];
                var current = new DensityFunction.NoiseHolder(null, noise);
                if (previous == null) {
                    buckets[slot] = current;
                    continue;
                }
                ColumnNoise.scan(0, key -> {
                    for (int step = 0; step < 49; step++) {
                        previous.m_224006_(4, 0, -8);
                        current.m_224006_(4, 0, -8);
                    }
                    return 0;
                });
                if (ColumnNoise.drainHits() != 96) throw new AssertionError("Horizontal sampler collision");
                break;
            }
            if (benchmark) {
                benchmarkSamples(holder, true, 1);
                benchmarkSamples(holder, false, 1);
                benchmarkSamples(holder, false, 2);
            }
        }

        private static class Probe implements DensityFunction.SimpleFunction {
            private final DensityFunction.NoiseHolder holder;
            private final AtomicInteger calls;

            Probe(DensityFunction.NoiseHolder holder, AtomicInteger calls) {
                this.holder = holder;
                this.calls = calls;
            }

            public double m_207386_(DensityFunction.FunctionContext p) {
                if (calls != null) calls.incrementAndGet();
                return holder.m_224006_(p.m_207115_(), p.m_207114_(), p.m_207113_());
            }
            public double m_207402_() { return -10; }
            public double m_207401_() { return 10; }
            public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() {
                throw new UnsupportedOperationException();
            }
        }

        private static void benchmarkSamples(DensityFunction.NoiseHolder holder, boolean fluid, int passes) {
            var f = new Probe(holder, null);
            var points = new ArrayList<DensityFunction.FunctionContext>();
            for (int x = -2; x < 2; x++) for (int y = -64; y < 320; y += fluid ? 12 : 8)
                points.add(new DensityFunction.SinglePointContext(x, fluid ? Math.floorDiv(y, 40) : y, 3));
            long[][] times = new long[2][11];
            for (int r = -5; r < 11; r++) {
                double expected = 0;
                for (int k = 0; k < 2; k++) {
                    int mode = (r + k) & 1;
                    double[] sum = {0};
                    Runnable run = () -> {
                        for (int pass = 0; pass < passes; pass++)
                            for (var p : points) sum[0] += fluid && mode == 1 ? ColumnNoise.fluid(f, p) : f.m_207386_(p);
                    };
                    long begin = System.nanoTime();
                    for (int i = 0; i < 300; i++) {
                        if (!fluid && mode == 1) ColumnNoise.runStart(run);
                        else run.run();
                    }
                    if (r >= 0) times[mode][r] = System.nanoTime() - begin;
                    if (k == 1 && sum[0] != expected) throw new AssertionError("Scoped noise checksum");
                    expected = sum[0];
                }
            }
            for (var row : times) Arrays.sort(row);
            System.out.printf("Synthetic %s median: direct %.3f ms, cached %.3f ms%n",
                fluid ? "fluid cells" : passes == 1 ? "unique structure columns" : "repeated structure columns",
                times[0][5] / 1e6, times[1][5] / 1e6);
        }
    }

    private static void checkLevelRandom() throws Exception {
        System.setProperty("forgescale.levelRandom", "true");
        if (LevelRandom.create(true) instanceof LevelRandom || !(LevelRandom.create(false) instanceof LevelRandom))
            throw new AssertionError("Incorrect RNG side");
        var shared = new LevelRandom(92);
        var reference = new LegacyRandomSource(92);
        for (int i = 0; i < 1024; i++) {
            if (reference.m_188503_(37) != shared.m_188503_(37) || reference.m_188500_() != shared.m_188500_()
                    || reference.m_188583_() != shared.m_188583_()) throw new AssertionError("RNG sequence changed");
        }
        long[] expected = new long[80000], actual = new long[expected.length];
        for (int i = 0; i < expected.length; i++) expected[i] = reference.m_188505_();
        var start = new CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            var tasks = new ArrayList<java.util.concurrent.Future<?>>();
            for (int n = 0; n < 8; n++) {
                int offset = n * 10000;
                tasks.add(pool.submit(() -> {
                    start.await();
                    for (int i = offset; i < offset + 10000; i++) actual[i] = shared.m_188505_();
                    return null;
                }));
            }
            start.countDown();
            for (var task : tasks) task.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        Arrays.sort(actual);
        Arrays.sort(expected);
        if (!Arrays.equals(actual, expected) || shared.m_188505_() != reference.m_188505_())
            throw new AssertionError("Interleaved or dropped random draws");
    }

    private static void checkSurfaces(boolean benchmark) throws Exception {
        System.setProperty("forgescale.aquiferSurface", "true");
        var cache = AquiferSurface.create();
        var calls = new AtomicInteger();
        Long2IntFunction sample = key -> {
            calls.incrementAndGet();
            return (int) key ^ (int) (key >>> 32);
        };
        for (int pass = 0; pass < 2; pass++) for (int x = -256; x <= 256; x += 4) {
            long key = (x & 0xffffffffL) | (-12L << 32);
            if (cache.computeIfAbsent(key, sample) != (x ^ -12)) throw new AssertionError("Surface alias");
        }
        if (calls.get() != 129 || AquiferSurface.create().computeIfAbsent(-12L << 32,
                (Long2IntFunction) key -> 99) != 99) throw new AssertionError("Shared surface state");
        if (!benchmark) return;
        var field = Class.forName("net.minecraft.world.level.levelgen.Aquifer$NoiseBasedAquifer")
            .getDeclaredField("f_188412_");
        field.setAccessible(true);
        var offsets = (int[][]) field.get(null);
        var random = new Random(42);
        long[] keys = new long[offsets.length * 512];
        int i = 0;
        for (int n = 0; n < 512; n++) {
            int x = random.nextInt(12) * 4 - 16, z = random.nextInt(12) * 4 - 16;
            for (int[] offset : offsets)
                keys[i++] = ((x + 16 * offset[0]) & 0xffffffffL) | ((long) (z + 16 * offset[1]) << 32);
        }
        var maps = List.of(new Long2IntOpenHashMap(), AquiferSurface.create());
        long[][] times = new long[2][11];
        for (int r = -8; r < 11; r++) {
            long expected = 0;
            for (int j = 0; j < 2; j++) {
                int mode = (r + j) & 1;
                var map = maps.get(mode);
                long sum = 0, start = System.nanoTime();
                for (int repeat = 0; repeat < 100; repeat++)
                    for (long key : keys) sum += map.computeIfAbsent(key, sample);
                if (r >= 0) times[mode][r] = System.nanoTime() - start;
                if (j != 0 && sum != expected) throw new AssertionError("Surface checksum");
                expected = sum;
            }
        }
        for (var row : times) Arrays.sort(row);
        System.out.printf("Warm aquifer stencil median: vanilla %.3f ms, optimized %.3f ms%n",
            times[0][5] / 1e6, times[1][5] / 1e6);
    }

    private static void checkWrap(ClassNode node) throws Exception {
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        node.accept(writer);
        var bytes = writer.toByteArray();
        var type = new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            Class<?> load() { return defineClass(null, bytes, 0, bytes.length); }
        }.load();
        var wrap = type.getMethod("m_75406_", double.class);
        for (double limit : new double[]{0, -0.0, 16777215.5, -16777215.5, 16777216, -16777216,
                33554432, -33554432, Double.POSITIVE_INFINITY, Double.NaN}) {
            for (double input : new double[]{Math.nextDown(limit), limit, Math.nextUp(limit)}) {
                double actual = (double) wrap.invoke(null, input);
                double expected = net.minecraft.world.level.levelgen.synth.PerlinNoise.m_75406_(input);
                if (Double.doubleToRawLongBits(actual) != Double.doubleToRawLongBits(expected))
                    throw new AssertionError("Coordinate wrap " + input);
            }
        }
    }

    private static void checkTerrainMath(ClassNode perlin, ClassNode octaves, boolean benchmark) throws Exception {
        for (int size : new int[]{12, 16}) {
            for (int i = -4096; i <= 4096; i++)
                if (TerrainMath.cell(i, size) != Math.floorDiv(i, size)) throw new AssertionError("Aquifer cell " + i);
            for (int i : new int[]{Integer.MIN_VALUE, Integer.MAX_VALUE, -30000000, 30000000})
                if (TerrainMath.cell(i, size) != Math.floorDiv(i, size)) throw new AssertionError("Aquifer limit " + i);
        }
        var original = CubicSpline.Multipoint.class.getDeclaredMethod("m_216148_", float[].class, float.class);
        original.setAccessible(true);
        float[] knots = {-2, -1, 0, 0.2f, 1, 3, 7};
        for (float k : knots)
            for (float v : new float[]{Math.nextDown(k), k, Math.nextUp(k), Float.NaN, -0f})
                if (TerrainMath.interval(knots, v) != (int) original.invoke(null, knots, v))
                    throw new AssertionError("Spline interval " + v);

        var type = new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            Class<?> define(ClassNode node) {
                var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
                node.accept(writer);
                var bytes = writer.toByteArray();
                return defineClass(null, bytes, 0, bytes.length);
            }
        };
        var simplex = new ClassNode();
        new ClassReader(SimplexNoise.class.getName()).accept(simplex, 0);
        type.define(simplex);
        var fast = type.define(perlin);
        var fastOctaves = type.define(octaves);
        var create = fastOctaves.getMethod("m_230520_", net.minecraft.util.RandomSource.class,
            int.class, double.class, double[].class);
        var octaveSample = fastOctaves.getMethod("m_75417_", double.class, double.class, double.class,
            double.class, double.class, boolean.class);
        double[] weights = {1, 0, 0.5, 1, 0.25, 1};
        var vanillaOctaves = net.minecraft.world.level.levelgen.synth.PerlinNoise.m_230520_(
            new LegacyRandomSource(42), -5, 1, weights);
        var optimizedOctaves = create.invoke(null, new LegacyRandomSource(42), -5, 1.0, weights);
        for (int i = -1024; i < 1024; i++) {
            double x = i * 32768.0, y = i * -0.125, z = Math.nextDown(-x);
            boolean fixedY = (i & 1) == 0;
            double expected = vanillaOctaves.m_75417_(x, y, z, 0.125, 0.5, fixedY);
            double actual = (double) octaveSample.invoke(optimizedOctaves, x, y, z, 0.125, 0.5, fixedY);
            if (Double.doubleToRawLongBits(expected) != Double.doubleToRawLongBits(actual))
                throw new AssertionError("Changed sparse octave sample " + i);
        }
        var constructor = fast.getConstructor(net.minecraft.util.RandomSource.class);
        var sample = fast.getMethod("m_75327_", double.class, double.class, double.class, double.class, double.class);
        var rng = new Random(407);
        for (long seed : new long[]{0, -1, 8675309}) {
            var baseline = new ImprovedNoise(new LegacyRandomSource(seed));
            var optimized = constructor.newInstance(new LegacyRandomSource(seed));
            for (int i = 0; i < 4096; i++) {
                double x = rng.nextDouble() * 60000000 - 30000000;
                double y = rng.nextDouble() * 384 - 64;
                double z = rng.nextDouble() * 60000000 - 30000000;
                double scale = i % 2 == 0 ? 0 : 0.125;
                double expected = baseline.m_75327_(x, y, z, scale, 0.5);
                double actual = (double) sample.invoke(optimized, x, y, z, scale, 0.5);
                if (Double.doubleToRawLongBits(actual) != Double.doubleToRawLongBits(expected))
                    throw new AssertionError("Changed Perlin sample " + i);
            }
        }
        if (benchmark) {
            var lookup = MethodHandles.publicLookup();
            var methods = List.of(
                lookup.unreflect(ImprovedNoise.class.getMethod("m_164308_", double.class, double.class, double.class))
                    .bindTo(new ImprovedNoise(new LegacyRandomSource(42))),
                lookup.unreflect(fast.getMethod("m_164308_", double.class, double.class, double.class))
                    .bindTo(constructor.newInstance(new LegacyRandomSource(42))));
            benchmarkNoise("500k Perlin", methods, 500000);
            benchmarkNoise("100k sparse octave", List.of(
                lookup.unreflect(vanillaOctaves.getClass().getMethod("m_75408_", double.class, double.class, double.class))
                    .bindTo(vanillaOctaves),
                lookup.unreflect(fastOctaves.getMethod("m_75408_", double.class, double.class, double.class))
                    .bindTo(optimizedOctaves)), 100000);
        }
    }

    private static void benchmarkNoise(String label, List<java.lang.invoke.MethodHandle> methods, int samples) {
        long[][] times = new long[2][11];
        try {
            for (int r = -6; r < 11; r++) {
                double expected = 0;
                for (int i = 0; i < 2; i++) {
                    int mode = (r + i) & 1;
                    var method = methods.get(mode);
                    double sum = 0;
                    long start = System.nanoTime();
                    for (int j = 0; j < samples; j++)
                        sum += (double) method.invokeExact(j * 0.07, j * -0.023, j * 0.16);
                    if (r >= 0) times[mode][r] = System.nanoTime() - start;
                    if (i == 1 && sum != expected) throw new AssertionError("Perlin checksum");
                    expected = sum;
                }
            }
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
        for (var row : times) Arrays.sort(row);
        System.out.printf("%s median: vanilla %.2f ms, optimized %.2f ms%n",
            label, times[0][5] / 1e6, times[1][5] / 1e6);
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

    private static void checkNoiseGraph(Map<String, ClassNode> transformed, boolean benchmark) throws Exception {
        System.setProperty("forgescale.structureDensity", "true");
        // Vanilla codec registration needs a live Forge registry. Isolate the arithmetic and mapping methods.
        var loader = new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.startsWith("net.minecraft.world.level.levelgen.DensityFunction")
                        && !name.equals("net.minecraft.world.level.levelgen.synth.BlendedNoise")
                        && !name.startsWith("serverfixes.forgescale.")
                        && !name.startsWith(NormalNoise.class.getName())
                        && !name.equals("net.minecraft.world.level.levelgen.synth.PerlinNoise")
                        && !name.startsWith("net.minecraft.util.CubicSpline")
                        && !name.equals(NoiseRouter.class.getName()))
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
                if (name.startsWith("net.minecraft.world.level.levelgen.DensityFunction") ||
                        name.equals(NoiseRouter.class.getName()) || name.endsWith("NormalNoise$NoiseParameters")
                        || name.endsWith("synth.BlendedNoise"))
                    node.methods.removeIf(m -> m.name.equals("<clinit>"));
                var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
                node.accept(writer);
                var bytes = writer.toByteArray();
                var type = defineClass(name, bytes, 0, bytes.length);
                if (resolve) resolveClass(type);
                return type;
            }
        };
        loader.loadClass(NoiseFixture.class.getName()).getMethod("run").invoke(null);
        loader.loadClass(ColumnFixture.class.getName()).getMethod("run", boolean.class).invoke(null, benchmark);
        loader.loadClass(ForgeScaleSchedulerTest.class.getName()).getMethod("densitySlice").invoke(null);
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
            System.setProperty("forgescale.biomeGraph", "true");
            NoiseGraph.start();
            try {
                var climate = NoiseGraph.biome(visitor);
                var root = NoiseGraph.map(s, climate);
                for (int i = 1; i < 6; i++)
                    if (NoiseGraph.map(s, climate) != root) throw new AssertionError("Repeated climate mapping");
                if (NoiseGraph.map(s, NoiseGraph.biome(visitor)) == root)
                    throw new AssertionError("Climate mapping crossed samplers");
                count.set(0);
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
                System.clearProperty("forgescale.biomeGraph");
            }
        }
    }

    private static void checkWorldgenDispatch() throws Exception {
        var mailbox = new ArrayList<Runnable>();
        Executor vanilla = mailbox::add;
        if (GenerationLane.route(vanilla, null, null, null) != vanilla || GenerationLane.busy(false, null))
            throw new AssertionError("Disabled lanes changed generation or drain state");
        if (WorldgenDispatcher.select(vanilla, null, null, null, null, null) != vanilla)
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
        if (ChunkWorkers.tag(vanilla, null, null, null) != vanilla || ChunkWorkers.route(vanilla, vanilla, null, false) != vanilla)
            throw new AssertionError("Unmarked or disabled executor was rerouted");
        var chunk = allocate(ProtoChunk.class);
        System.setProperty("forgescale.parallelChunks", "true");
        System.setProperty("forgescale.terrainWorkers", "4");
        var trace = ChunkPipeline.start();
        var source = new ChunkWorkers.Source(ChunkWorkers.start(), vanilla, true, null);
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
            System.clearProperty("forgescale.terrainWorkers");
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

    private static void pathTrace() throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/path_trace.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var trace = initializeCoreMod().forgescale_path_trace");
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("trace.target.class")).accept(owner, 0);
        String name = (String) engine.eval("trace.target.methodName");
        String desc = (String) engine.eval("trace.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        long returns = Arrays.stream(method.instructions.toArray())
            .filter(i -> i.getOpcode() == org.objectweb.asm.Opcodes.ARETURN).count();
        engine.put("method", method);
        engine.eval("trace.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        var hooks = Arrays.stream(method.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
            .map(MethodInsnNode.class::cast).filter(c -> c.owner.equals("serverfixes/forgescale/PathTrace")).toList();
        if (hooks.stream().filter(c -> c.name.equals("begin")).count() != 1
                || hooks.stream().filter(c -> c.name.equals("end")).count() != returns || returns == 0)
            throw new AssertionError("Path trace hooks missing");
        for (var hook : hooks) {
            if (Arrays.stream(Class.forName("serverfixes.forgescale.PathTrace").getMethods())
                    .noneMatch(m -> m.getName().equals(hook.name)
                        && org.objectweb.asm.Type.getMethodDescriptor(m).equals(hook.desc)))
                throw new AssertionError("Hook signature mismatch: " + hook.name + hook.desc);
        }
        // Link the patched class so the JVM's own verifier checks types and stack frames.
        var writer = new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] patched = writer.toByteArray();
        String binary = owner.name.replace('/', '.');
        var loader = new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                if (!wanted.equals(binary)) return super.loadClass(wanted, resolve);
                var loaded = findLoadedClass(wanted);
                return loaded != null ? loaded : defineClass(wanted, patched, 0, patched.length);
            }
        };
        Class.forName(binary, true, loader);
        PathTrace.drain();
        PathTrace.record(null, 5, true, false);
        PathTrace.record(null, 9, false, true);
        var window = PathTrace.drain();
        if (window.calls() != 2 || window.nanos() != 14 || window.maxNanos() != 9 || window.noPath() != 1
                || window.offThread() != 1 || window.types().get(null)[0] != 2 || PathTrace.drain().calls() != 0)
            throw new AssertionError("Path trace counters: " + window);
    }

    private static void pathBudget() throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/path_budget.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var budget = initializeCoreMod().forgescale_path_budget");
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("budget.target.class")).accept(owner, 0);
        String name = (String) engine.eval("budget.target.methodName");
        String desc = (String) engine.eval("budget.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("budget.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        // Link the patched class so the JVM's own verifier checks types and stack frames.
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] patched = writer.toByteArray();
        String binary = owner.name.replace('/', '.');
        var loader = new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                if (!wanted.equals(binary)) return super.loadClass(wanted, resolve);
                var loaded = findLoadedClass(wanted);
                return loaded != null ? loaded : defineClass(wanted, patched, 0, patched.length);
            }
        };
        Class.forName(binary, true, loader);

        var goal = new BlockPos(10, 64, 10);
        var walking = new net.minecraft.world.level.pathfinder.Path(
            new ArrayList<>(List.of(new net.minecraft.world.level.pathfinder.Node(1, 64, 1))), goal, false);
        var finished = new net.minecraft.world.level.pathfinder.Path(new ArrayList<>(), goal, false);
        var near = Set.of(new BlockPos(14, 66, 12));
        var far = Set.of(new BlockPos(19, 64, 10));
        PathBudget.start();
        if (PathBudget.keep(walking, near, true)) throw new AssertionError("Deferred within budget");
        PathBudget.spend(PathBudget.NANOS);
        if (!PathBudget.keep(walking, near, true)) throw new AssertionError("Refresh not deferred");
        if (PathBudget.keep(null, near, true) || PathBudget.keep(finished, near, true)
                || PathBudget.keep(walking, far, true) || PathBudget.keep(walking, near, false))
            throw new AssertionError("Deferred a search that was needed");
        var foreign = new boolean[1];
        var thread = new Thread(() -> foreign[0] = PathBudget.keep(walking, near, true));
        thread.start();
        thread.join();
        if (foreign[0]) throw new AssertionError("Deferred off the server thread");
        PathBudget.tick();
        if (PathBudget.keep(walking, near, true)) throw new AssertionError("Budget not reset");
        if (PathBudget.drain() != 1 || PathBudget.drain() != 0) throw new AssertionError("Deferral count");
    }

    private static void structureLock() throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/structure_lock.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var lock = initializeCoreMod().forgescale_structure_lock");
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("lock.target.class")).accept(owner, 0);
        String name = (String) engine.eval("lock.target.methodName");
        String desc = (String) engine.eval("lock.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("lock.transformer(method)");
        if ((method.access & Opcodes.ACC_SYNCHRONIZED) == 0 || (method.access & Opcodes.ACC_PUBLIC) == 0)
            throw new AssertionError("Structure placement not locked: " + method.access);
    }

    private static void releaseNoise() throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/release_noise.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var release = initializeCoreMod().forgescale_release_noise");
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("release.target.class")).accept(owner, 0);
        String name = (String) engine.eval("release.target.methodName");
        String desc = (String) engine.eval("release.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("release.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] patched = writer.toByteArray();
        String binary = owner.name.replace('/', '.');
        var loader = new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                if (!wanted.equals(binary)) return super.loadClass(wanted, resolve);
                var loaded = findLoadedClass(wanted);
                return loaded != null ? loaded : defineClass(wanted, patched, 0, patched.length);
            }
        };
        Class.forName(binary, false, loader).getDeclaredMethods();
    }

    public static void main(String[] args) throws Exception {
        releaseNoise();
        structureLock();
        pathTrace();
        pathBudget();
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
        checkHooks(engine, Map.of("level_random", List.of("create")));
        checkLevelRandom();
        engine.eval("var waitHook = initializeCoreMod().forgescale_chunk_wait");
        var cache = new ClassNode();
        new ClassReader((String) engine.eval("waitHook.target.class")).accept(cache, 0);
        engine.put("cacheClass", cache);
        engine.eval("initializeCoreMod().forgescale_readiness.transformer(cacheClass)");
        var async = cache.methods.stream().filter(m -> m.name.equals("forgescale$requestFull")).findFirst().orElseThrow();
        new Analyzer<>(new BasicVerifier()).analyze(cache.name, async);
        var requests = Arrays.stream(async.instructions.toArray()).filter(MethodInsnNode.class::isInstance)
            .map(MethodInsnNode.class::cast).toList();
        if (requests.size() != 1 || !requests.get(0).name.equals("m_8456_")
                || requests.get(0).getPrevious().getOpcode() != org.objectweb.asm.Opcodes.ICONST_0
                || cache.methods.stream().noneMatch(m -> m.name.equals("m_8456_") && m.desc.equals(requests.get(0).desc)))
            throw new AssertionError("FULL bridge forced loading or waited");
        String waitName = (String) engine.eval("waitHook.target.methodName");
        String waitDesc = (String) engine.eval("waitHook.target.methodDesc");
        var lookup = cache.methods.stream().filter(m -> m.name.equals(waitName) && m.desc.equals(waitDesc))
            .findFirst().orElseThrow();
        engine.put("lookup", lookup);
        engine.eval("waitHook.transformer(lookup)");
        new Analyzer<>(new BasicVerifier()).analyze(cache.name, lookup);
        var transformedCache = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cache.accept(transformedCache);
        byte[] cacheBytes = transformedCache.toByteArray();
        new ClassLoader(ForgeScaleTest.class.getClassLoader()) {
            void verifyBridge() throws Exception {
                var type = defineClass(null, cacheBytes, 0, cacheBytes.length);
                if (!ChunkReadiness.class.isAssignableFrom(type)
                        || type.getMethod("forgescale$requestFull", int.class, int.class).getReturnType() != CompletableFuture.class)
                    throw new AssertionError("Nonblocking request interface not installed");
            }
        }.verifyBridge();
        var calls = Arrays.stream(lookup.instructions.toArray())
            .filter(MethodInsnNode.class::isInstance).map(MethodInsnNode.class::cast)
            .map(call -> call.name).toList();
        int wait = calls.indexOf("m_18701_");
        if (wait <= 0 || !calls.contains("await") || !calls.get(wait - 1).equals("nanoTime") || !calls.get(wait + 1).equals("record")
                || !calls.get(wait + 2).equals("join")) throw new AssertionError(calls);

        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/loaded_queries.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        checkQuery(engine, "forgescale_scp151");
        checkQuery(engine, "forgescale_waystone");
        checkMissingChunk();
        checkPredicates(engine);
        checkPipeline(engine, args.length > 1);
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
