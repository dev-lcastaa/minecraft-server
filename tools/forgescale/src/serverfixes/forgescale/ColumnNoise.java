package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2IntFunction;
import java.util.Arrays;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

public final class ColumnNoise {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.columnNoise");
    private static final ThreadLocal<ColumnNoise> local = ThreadLocal.withInitial(ColumnNoise::new);
    private static final LongAdder hits = new LongAdder();
    private static final LongAdder misses = new LongAdder();
    private final NormalNoise[] sources = new NormalNoise[32];
    private final long[] xs = new long[32], zs = new long[32], ys = new long[32];
    private final double[] values = new double[32];
    private boolean scanning;
    private int reused, computed;

    static int scan(long key, Long2IntFunction column) {
        var cache = local.get();
        if (cache.scanning) return column.get(key);
        cache.scanning = true;
        try {
            return column.get(key);
        } finally {
            cache.scanning = false;
            Arrays.fill(cache.sources, null);
            hits.add(cache.reused);
            misses.add(cache.computed);
            cache.reused = cache.computed = 0;
        }
    }

    // Reuse horizontal noise across Y steps only for exactly identical inputs.
    public static double sample(NormalNoise source, double x, double y, double z) {
        if (!ENABLED || y != 0 || source.getClass() != NormalNoise.class) return source.m_75380_(x, y, z);
        var c = local.get();
        if (!c.scanning) return source.m_75380_(x, y, z);
        int slot = System.identityHashCode(source) & 31;
        long bx = Double.doubleToRawLongBits(x), by = Double.doubleToRawLongBits(y), bz = Double.doubleToRawLongBits(z);
        if (c.sources[slot] == source && c.xs[slot] == bx && c.ys[slot] == by && c.zs[slot] == bz) {
            c.reused++;
            return c.values[slot];
        }
        double value = source.m_75380_(x, y, z);
        c.sources[slot] = source;
        c.xs[slot] = bx;
        c.ys[slot] = by;
        c.zs[slot] = bz;
        c.computed++;
        return c.values[slot] = value;
    }

    static long drainHits() { return hits.sumThenReset(); }

    static void report() {
        if (ENABLED) LogUtils.getLogger().info("ForgeScale column noise: reused={} computed={}",
            drainHits(), misses.sumThenReset());
    }
}
