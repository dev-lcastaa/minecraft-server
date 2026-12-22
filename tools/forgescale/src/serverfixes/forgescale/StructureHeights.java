package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntBinaryOperator;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

public final class StructureHeights {
    static final boolean COLUMNS = Boolean.getBoolean("forgescale.startColumns");
    public static final boolean DENSITY = Boolean.getBoolean("forgescale.structureDensity");
    static final boolean SPLIT = DENSITY && Boolean.getBoolean("forgescale.splitDensity");
    private final AtomicInteger upperSamples = new AtomicInteger(), upperHits = new AtomicInteger();
    private static final ThreadLocal<Slice> slice = new ThreadLocal<>();
    private final AtomicInteger launches = new AtomicInteger(), reused = new AtomicInteger();
    private final AtomicInteger columnBatches = new AtomicInteger();
    private static volatile StructureHeights current;
    private final ChunkWorkers workers;
    private final AtomicInteger corners = new AtomicInteger();
    private final AtomicInteger prepared = new AtomicInteger();
    private final AtomicInteger used = new AtomicInteger();
    private final AtomicInteger ready = new AtomicInteger();
    private final AtomicInteger fallback = new AtomicInteger();
    private final AtomicInteger offloaded = new AtomicInteger();
    private final AtomicInteger claimed = new AtomicInteger();
    private final AtomicInteger failed = new AtomicInteger();

    StructureHeights(ChunkWorkers workers) {
        this.workers = workers;
    }

    static void start() {
        if (Boolean.getBoolean("forgescale.parallelStructures"))
            current = new StructureHeights(new ChunkWorkers(2, 16, "structure"));
        LogUtils.getLogger().info("ForgeScale structure height workers={}", current == null ? 0 : 2);
    }

    static void stop() {
        var active = current;
        current = null;
        if (active != null) active.workers.close();
    }

    static void report() {
        var active = current;
        if (active != null) LogUtils.getLogger().info(
            "ForgeScale structure heights: cornerBatches={} prepared={} used={} ready={} fallback={} "
                + "offloaded={} claimed={} failed={} columnBatches={} densityBatches={} densityHits={} upperSamples={} upperHits={}",
            active.corners.getAndSet(0), active.prepared.getAndSet(0), active.used.getAndSet(0),
            active.ready.getAndSet(0), active.fallback.getAndSet(0), active.offloaded.getAndSet(0),
            active.claimed.getAndSet(0), active.failed.getAndSet(0), active.columnBatches.getAndSet(0),
            active.launches.getAndSet(0), active.reused.getAndSet(0),
            active.upperSamples.getAndSet(0), active.upperHits.getAndSet(0));
    }

    static void runStart(Runnable task) {
        var previous = slice.get();
        slice.set(new Slice());
        try {
            task.run();
        } finally {
            if (previous == null) slice.remove();
            else slice.set(previous);
        }
    }

    static final class Slice {
        int stride, x, z, first;
        BlendedNoise source;
        FutureTask<double[]> values, upper;
        int top;

        private static FutureTask<double[]> batch(StructureHeights pool, BlendedNoise noise,
                int x, int y, int z, int step, int count) {
            return pool.submit((px, pz) -> {
                double[] result = new double[count];
                for (int i = 0; i < count; i++)
                    result[i] = noise.m_207386_(new DensityFunction.SinglePointContext(px, y + (i + 1) * step, pz));
                return result;
            }, x, z);
        }

        Double lookup(StructureHeights pool, BlendedNoise noise, int cx, int y, int cz) {
            if (source != noise || x != cx || z != cz) {
                x = cx;
                z = cz;
                source = noise;
                first = y;
                // Only immutable vanilla noise and primitive coordinates cross the thread boundary.
                values = batch(pool, noise, cx, y, cz, stride, 16);
                if (values != null) pool.launches.incrementAndGet();
                int extra = Math.min(32, (top - y) / stride - 16);
                upper = SPLIT && extra > 0 && values != null
                    ? batch(pool, noise, cx, y + 16 * stride, cz, stride, extra) : null;
                if (upper != null) pool.upperSamples.addAndGet(extra);
                return null;
            }
            int delta = y - first;
            if (delta <= 0 || delta % stride != 0) return null;
            int index = delta / stride - 1;
            var batch = index < 16 ? values : upper;
            if (batch == null || !batch.isDone()) return null;
            double[] data = completed(batch);
            int offset = index < 16 ? index : index - 16;
            if (offset >= data.length) return null;
            (index < 16 ? pool.reused : pool.upperHits).incrementAndGet();
            return data[offset];
        }
    }

    public static void beginSlice(int stride, int minCell, int cells) {
        var state = slice.get();
        if (state != null) {
            state.stride = stride;
            state.top = (minCell + cells) * stride;
            state.source = null;
        }
    }

    public static Double blend(BlendedNoise noise, DensityFunction.FunctionContext context) {
        var active = current;
        if (active == null || noise.getClass() != BlendedNoise.class || !(context instanceof NoiseChunk)) return null;
        var state = slice.get();
        return state == null || state.stride <= 0 ? null
            : state.lookup(active, noise, context.m_207115_(), context.m_207114_(), context.m_207113_());
    }

    private static IntBinaryOperator sampler(ChunkGenerator generator, LevelHeightAccessor height, RandomState random) {
        if (!(generator instanceof NoiseBasedChunkGenerator noise) || !(height instanceof ProtoChunk chunk)
                || chunk.getClass() != ProtoChunk.class || chunk.m_187675_() || chunk.m_183376_() != null) return null;
        // Vanilla noise columns need the dimension bounds, not the mutable protochunk or structure RNG.
        var bounds = LevelHeightAccessor.m_186487_(height.m_141937_(), height.m_141928_());
        return (x, z) -> noise.m_214096_(x, z, Heightmap.Types.WORLD_SURFACE_WG, bounds, random);
    }

    public static List<NoiseColumn> columns(List<BlockPos> positions, ChunkGenerator generator,
            LevelHeightAccessor height, RandomState random) {
        var active = current;
        if (!COLUMNS || active == null || positions.size() != 4 || !(generator instanceof NoiseBasedChunkGenerator noise)
                || !(height instanceof ProtoChunk chunk) || chunk.getClass() != ProtoChunk.class
                || chunk.m_187675_() || chunk.m_183376_() != null) return null;
        var bounds = LevelHeightAccessor.m_186487_(height.m_141937_(), height.m_141928_());
        return active.sampleColumns(positions, (x, z) -> noise.m_214184_(x, z, bounds, random));
    }

    <T> List<T> sampleColumns(List<BlockPos> positions, BiFunction<Integer, Integer, T> sample) {
        columnBatches.incrementAndGet();
        var tasks = new ArrayList<FutureTask<T>>(positions.size());
        tasks.add(null);
        for (int i = 1; i < positions.size(); i++) {
            var pos = positions.get(i);
            tasks.add(submit(sample, pos.m_123341_(), pos.m_123343_()));
        }
        var result = new ArrayList<T>(positions.size());
        for (int i = 0; i < positions.size(); i++) {
            var pos = positions.get(i);
            result.add(resolve(tasks.get(i), sample, pos.m_123341_(), pos.m_123343_()));
        }
        return result;
    }

    private <T> FutureTask<T> submit(BiFunction<Integer, Integer, T> sample, int x, int z) {
        Thread owner = Thread.currentThread();
        var task = new FutureTask<T>(() -> {
            if (Thread.currentThread() == owner) claimed.incrementAndGet();
            else offloaded.incrementAndGet();
            return sample.apply(x, z);
        }) {
            @Override protected void setException(Throwable error) {
                super.setException(error);
                failed.incrementAndGet();
                LogUtils.getLogger().error("ForgeScale structure height failed at {},{}", x, z, error);
            }
        };
        if (workers.submit(task, 0)) return task;
        fallback.incrementAndGet();
        return null;
    }

    private static <T> T resolve(FutureTask<T> task, BiFunction<Integer, Integer, T> sample, int x, int z) {
        if (task == null) return sample.apply(x, z);
        // Claim queued work on demand rather than waiting behind other structure batches.
        task.run();
        return completed(task);
    }

    private static <T> T completed(FutureTask<T> task) {
        try {
            return task.get();
        } catch (ExecutionException failure) {
            throw new CompletionException(failure.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during structure preparation", interrupted);
        }
    }

    public static int[] corners(Structure.GenerationContext context, int x, int dx, int z, int dz) {
        var active = current;
        if (active == null) return null;
        var sample = sampler(context.f_226622_(), context.f_226629_(), context.f_226624_());
        return sample == null ? null : active.sampleCorners(sample, x, dx, z, dz);
    }

    int[] sampleCorners(IntBinaryOperator sample, int x, int dx, int z, int dz) {
        corners.incrementAndGet();
        BiFunction<Integer, Integer, Integer> height = sample::applyAsInt;
        var second = submit(height, x, z + dz);
        var third = submit(height, x + dx, z);
        var fourth = submit(height, x + dx, z + dz);
        // First occupied height is one below first free height. Preserve vanilla corner order.
        return new int[] {sample.applyAsInt(x, z) - 1, resolve(second, height, x, z + dz) - 1,
            resolve(third, height, x + dx, z) - 1, resolve(fourth, height, x + dx, z + dz) - 1};
    }

    private record Column(int x, int z) {}

    public final class Batch {
        private final HashMap<Column, FutureTask<Integer>> columns = new HashMap<>();
        private final BiFunction<Integer, Integer, Integer> sample;

        Batch(IntBinaryOperator sample) {
            this.sample = sample::applyAsInt;
        }

        boolean add(int x, int z) {
            var key = new Column(x, z);
            if (columns.containsKey(key)) return true;
            var task = submit(sample, x, z);
            if (task == null) return false;
            columns.put(key, task);
            prepared.incrementAndGet();
            return true;
        }

        Integer take(int x, int z) {
            var task = columns.remove(new Column(x, z));
            if (task == null) return null;
            used.incrementAndGet();
            if (task.isDone()) ready.incrementAndGet();
            return resolve(task, sample, x, z);
        }
    }

    public static Batch prepare(List<StructureTemplate.StructureBlockInfo> connectors, boolean rigid,
                                ChunkGenerator generator, LevelHeightAccessor height, RandomState random) {
        var active = current;
        if (active == null || rigid || connectors.size() < 2) return null;
        var sample = sampler(generator, height, random);
        if (sample == null) return null;
        var batch = active.new Batch(sample);
        for (int i = 0; i < Math.min(8, connectors.size()); i++) {
            var pos = connectors.get(i).f_74675_();
            if (!batch.add(pos.m_123341_(), pos.m_123343_())) break;
        }
        return batch;
    }

    public static int height(ChunkGenerator generator, int x, int z, Heightmap.Types type,
                             LevelHeightAccessor height, RandomState random, Batch batch) {
        if (batch != null && type == Heightmap.Types.WORLD_SURFACE_WG) {
            Integer result = batch.take(x, z);
            if (result != null) return result;
        }
        return generator.m_223221_(x, z, type, height, random);
    }
}
