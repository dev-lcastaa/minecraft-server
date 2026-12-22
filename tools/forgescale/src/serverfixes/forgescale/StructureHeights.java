package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

public final class StructureHeights {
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
                + "offloaded={} claimed={} failed={}",
            active.corners.getAndSet(0), active.prepared.getAndSet(0), active.used.getAndSet(0),
            active.ready.getAndSet(0), active.fallback.getAndSet(0), active.offloaded.getAndSet(0),
            active.claimed.getAndSet(0), active.failed.getAndSet(0));
    }

    private static IntBinaryOperator sampler(ChunkGenerator generator, LevelHeightAccessor height, RandomState random) {
        if (!(generator instanceof NoiseBasedChunkGenerator noise) || !(height instanceof ProtoChunk chunk)
                || chunk.getClass() != ProtoChunk.class || chunk.m_187675_() || chunk.m_183376_() != null) return null;
        // Vanilla noise columns need the dimension bounds, not the mutable protochunk or structure RNG.
        var bounds = LevelHeightAccessor.m_186487_(height.m_141937_(), height.m_141928_());
        return (x, z) -> noise.m_214096_(x, z, Heightmap.Types.WORLD_SURFACE_WG, bounds, random);
    }

    static FutureTask<Integer> warm(NoiseBasedChunkGenerator generator, RandomState random,
            LevelHeightAccessor bounds, Heightmap.Types type, int x, int z) {
        var active = current;
        if (active == null || !HeightCache.active()) return null;
        return active.submit((cx, cz) -> generator.m_214096_(cx, cz, type, bounds, random), x, z);
    }

    private FutureTask<Integer> submit(IntBinaryOperator sample, int x, int z) {
        Thread owner = Thread.currentThread();
        var task = new FutureTask<Integer>(() -> {
            if (Thread.currentThread() == owner) claimed.incrementAndGet();
            else offloaded.incrementAndGet();
            return sample.applyAsInt(x, z);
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

    private static int resolve(FutureTask<Integer> task, IntBinaryOperator sample, int x, int z) {
        if (task == null) return sample.applyAsInt(x, z);
        // Claim queued work on demand rather than waiting behind other structure batches.
        task.run();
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
        var second = submit(sample, x, z + dz);
        var third = submit(sample, x + dx, z);
        var fourth = submit(sample, x + dx, z + dz);
        // First occupied height is one below first free height. Preserve vanilla corner order.
        return new int[] {sample.applyAsInt(x, z) - 1, resolve(second, sample, x, z + dz) - 1,
            resolve(third, sample, x + dx, z) - 1, resolve(fourth, sample, x + dx, z + dz) - 1};
    }

    private record Column(int x, int z) {}

    public final class Batch {
        private final HashMap<Column, FutureTask<Integer>> columns = new HashMap<>();
        private final IntBinaryOperator sample;

        Batch(IntBinaryOperator sample) {
            this.sample = sample;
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
