package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

// Learn a repeated first height probe per level without replaying structure callbacks or RNG.
final class StartColumns {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.startColumns");
    private static final ThreadLocal<Probe> current = new ThreadLocal<>();
    private static final LongAdder scheduled = new LongAdder(), matched = new LongAdder(), ready = new LongAdder();
    private final HashMap<Offset, Integer> counts = new HashMap<>();
    private int starts;
    private volatile Offset prediction;

    record Offset(int dx, int dz, Heightmap.Types type) {}

    static final class Probe {
        final int x, z;
        Offset first;
        Probe(int x, int z) { this.x = x; this.z = z; }
    }

    static void observe(int x, int z, Heightmap.Types type) {
        var probe = current.get();
        if (probe == null || probe.first != null) return;
        if (type != Heightmap.Types.WORLD_SURFACE_WG && type != Heightmap.Types.OCEAN_FLOOR_WG) return;
        int dx = x - probe.x, dz = z - probe.z;
        if (dx >= 0 && dx < 16 && dz >= 0 && dz < 16) probe.first = new Offset(dx, dz, type);
    }

    // Only the serialized structure owner updates this window.
    void learn(Offset first) {
        if (first != null) counts.merge(first, 1, Integer::sum);
        if (++starts == 64) {
            prediction = counts.entrySet().stream().filter(e -> e.getValue() > 32)
                .map(e -> e.getKey()).findFirst().orElse(null);
            starts = 0;
            counts.clear();
        }
    }

    Offset prediction() { return prediction; }

    Runnable prepare(Runnable task, ChunkAccess chunk, NoiseBasedChunkGenerator generator, RandomState random) {
        int x = chunk.m_7697_().f_45578_ * 16, z = chunk.m_7697_().f_45579_ * 16;
        var offset = prediction;
        FutureTask<Integer> sample = null;
        if (offset != null) {
            var bounds = LevelHeightAccessor.m_186487_(chunk.m_141937_(), chunk.m_141928_());
            sample = StructureHeights.warm(generator, random, bounds, offset.type, x + offset.dx, z + offset.dz);
            if (sample != null) scheduled.increment();
        }
        var pending = sample;
        return () -> {
            var probe = new Probe(x, z);
            boolean finished = pending != null && pending.isDone();
            current.set(probe);
            try {
                task.run();
            } finally {
                current.remove();
                learn(probe.first);
                if (pending != null && offset.equals(probe.first)) {
                    matched.increment();
                    if (finished && !pending.isCancelled()) ready.increment();
                }
            }
        };
    }

    static void report() {
        if (ENABLED) LogUtils.getLogger().info("ForgeScale start columns: scheduled={} matched={} finishedBeforeStart={}",
            scheduled.sumThenReset(), matched.sumThenReset(), ready.sumThenReset());
    }
}
