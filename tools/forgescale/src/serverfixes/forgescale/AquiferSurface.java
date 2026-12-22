package serverfixes.forgescale;

import it.unimi.dsi.fastutil.longs.Long2IntFunction;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

// Only for NoiseChunk's private, append-only preliminary surface map.
public final class AquiferSurface extends Long2IntOpenHashMap {
    public static final boolean ENABLED = Boolean.getBoolean("forgescale.aquiferSurface");
    private long[] columns;
    private int[] heights;

    public static Long2IntMap create() {
        return ENABLED ? new AquiferSurface() : new Long2IntOpenHashMap();
    }

    @Override public int computeIfAbsent(long column, Long2IntFunction sample) {
        // Small structure probes rarely reuse a stencil; avoid allocating a grid for them.
        if (columns == null) {
            if (size() < 32) return load(column, sample);
            heights = new int[1024];
            columns = new long[1024];
            java.util.Arrays.fill(columns, Long.MIN_VALUE + 1); // Not a quart-aligned column.
        }
        int x = (int) column, z = (int) (column >>> 32);
        int slot = ((x >> 2) & 31) | (((z >> 2) & 31) << 5);
        if (columns[slot] == column) return heights[slot];
        int result = load(column, sample);
        columns[slot] = column;
        heights[slot] = result;
        return result;
    }

    private int load(long column, Long2IntFunction sample) {
        if (!ColumnNoise.ENABLED) return super.computeIfAbsent(column, sample);
        return super.computeIfAbsent(column, (Long2IntFunction) key -> ColumnNoise.scan(key, sample));
    }
}
