package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2IntFunction;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

public final class ColumnNoise {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.columnNoise");
    static final boolean FLUID = Boolean.getBoolean("forgescale.fluidNoise");
    static final boolean START = Boolean.getBoolean("forgescale.startNoise");
    private static final ThreadLocal<ColumnNoise> local = ThreadLocal.withInitial(ColumnNoise::new);
    private static final LongAdder hits = new LongAdder();
    private static final LongAdder misses = new LongAdder();
    private static final LongAdder fluidHits = new LongAdder(), fluidMisses = new LongAdder();
    private static final LongAdder startHits = new LongAdder(), startMisses = new LongAdder();
    private static final LongAdder bypassed = new LongAdder();
    private final Samples horizontal = new Samples(32);
    private Samples starts, fluids;
    private boolean scanning, starting, fluid;
    private int probes, repeats, cooldown;

    // Only the immutable numerical sampler is memoized, never the enclosing density function.
    private final class Samples {
        private final Object[] sources;
        private final long[] xs, ys, zs;
        private final double[] values;
        private int reused, computed;
        private WeakReference<NormalNoise> last;

        Samples(int size) {
            sources = new Object[size];
            xs = new long[size];
            ys = new long[size];
            zs = new long[size];
            values = new double[size];
        }

        double get(NormalNoise source, double x, double y, double z) {
            long bx = Double.doubleToRawLongBits(x), by = Double.doubleToRawLongBits(y), bz = Double.doubleToRawLongBits(z);
            int hash = System.identityHashCode(source);
            if (this != horizontal) {
                long bits = bx ^ Long.rotateLeft(by, 21) ^ Long.rotateLeft(bz, 42);
                hash ^= Long.hashCode((bits ^ (bits >>> 29)) * 0x9e3779b97f4a7c15L);
            }
            int slot = hash & (sources.length - 1);
            if (matches(slot, source, bx, by, bz)) {
                if (this == fluids) fluidHits.increment();
                else reused++;
                return values[slot];
            }
            if (FLUID && this == horizontal && sources[slot] != null && sources[slot] != source) {
                slot ^= 16;
                if (matches(slot, source, bx, by, bz)) {
                    reused++;
                    return values[slot];
                }
            }
            double value = source.m_75380_(x, y, z);
            if (this == fluids) {
                fluidMisses.increment();
                if (last == null || !last.refersTo(source)) last = new WeakReference<>(source);
                sources[slot] = last;
            } else {
                sources[slot] = source;
                computed++;
            }
            xs[slot] = bx;
            ys[slot] = by;
            zs[slot] = bz;
            return values[slot] = value;
        }

        private boolean matches(int i, NormalNoise source, long x, long y, long z) {
            Object cached = sources[i];
            return (cached == source || cached instanceof WeakReference<?> ref && ref.get() == source)
                && xs[i] == x && ys[i] == y && zs[i] == z;
        }

        void clear(LongAdder reusedTotal, LongAdder computedTotal) {
            Arrays.fill(sources, null);
            reusedTotal.add(reused);
            computedTotal.add(computed);
            reused = computed = 0;
        }
    }

    public static double fluid(DensityFunction function, DensityFunction.FunctionContext point) {
        if (!FLUID) return function.m_207386_(point);
        var cache = local.get();
        boolean previous = cache.fluid;
        cache.fluid = true;
        try {
            return function.m_207386_(point);
        } finally {
            cache.fluid = previous;
        }
    }

    static void runStart(Runnable task) {
        var cache = local.get();
        if (cache.starting) {
            task.run();
            return;
        }
        boolean skip = cache.cooldown > 0;
        cache.starting = true;
        try {
            task.run();
        } finally {
            cache.starting = false;
            if (skip) {
                cache.cooldown--;
                bypassed.increment();
            } else if (cache.starts != null) {
                cache.probes += cache.starts.reused + cache.starts.computed;
                cache.repeats += cache.starts.reused;
                cache.starts.clear(startHits, startMisses);
                // Unique columns cost more to cache. Sample again after a bounded pause.
                if (cache.probes >= 2048) {
                    if (cache.repeats * 5 < cache.probes) cache.cooldown = 128;
                    cache.probes = cache.repeats = 0;
                }
            }
        }
    }

    static int scan(long key, Long2IntFunction column) {
        var cache = local.get();
        if (cache.scanning) return column.get(key);
        cache.scanning = true;
        try {
            return column.get(key);
        } finally {
            cache.scanning = false;
            cache.horizontal.clear(hits, misses);
        }
    }

    // Never reuse graph nodes or mutable contexts, only bit-identical inputs to vanilla noise.
    public static double sample(NormalNoise source, double x, double y, double z) {
        if ((!FLUID && !START && (!ENABLED || y != 0)) || source.getClass() != NormalNoise.class)
            return source.m_75380_(x, y, z);
        return local.get().lookup(source, x, y, z);
    }

    private double lookup(NormalNoise source, double x, double y, double z) {
        if (fluid) {
            if (fluids == null) fluids = new Samples(128);
            return fluids.get(source, x, y, z);
        }
        if (scanning && y == 0) return horizontal.get(source, x, y, z);
        if (starting && cooldown == 0) {
            if (starts == null) starts = new Samples(2048);
            return starts.get(source, x, y, z);
        }
        return source.m_75380_(x, y, z);
    }

    static long drainHits() { return hits.sumThenReset(); }
    static long drainFluidHits() { return fluidHits.sumThenReset(); }
    static long drainStartHits() { return startHits.sumThenReset(); }
    static long drainBypassed() { return bypassed.sumThenReset(); }

    static void report() {
        if (ENABLED) LogUtils.getLogger().info("ForgeScale column noise: reused={} computed={}",
            drainHits(), misses.sumThenReset());
        if (FLUID || START) LogUtils.getLogger().info(
            "ForgeScale scoped noise: fluidHits={} fluidComputed={} startHits={} startComputed={} startsBypassed={}",
            drainFluidHits(), fluidMisses.sumThenReset(), drainStartHits(), startMisses.sumThenReset(), drainBypassed());
    }
}
