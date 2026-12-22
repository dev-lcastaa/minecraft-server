package serverfixes.forgescale;

import net.minecraft.core.BlockPos;

public final class TerrainMath {
    public static final boolean FAST_WRAP = Boolean.getBoolean("forgescale.fastWrap");
    public static final boolean ENABLED = Boolean.getBoolean("forgescale.terrainMath");
    public static final boolean AQUIFER_INDICES = Boolean.getBoolean("forgescale.aquiferIndices");
    public static final boolean AQUIFER_SEARCH = Boolean.getBoolean("forgescale.aquiferSearch");

    // Three 21-bit results: 11 bits of squared distance and 10 bits of grid index.
    // A negative result leaves the entire search (including random draws) to vanilla.
    public static long nearest(long[] cells, int base, int width, int depth, int x, int y, int z) {
        // Keep both neighboring Y cells inside BlockPos's signed 12-bit range.
        if (cells.length > 1024 || y < -2029 || y > 2026 || x < -30000000 || x > 30000000
                || z < -30000000 || z > 30000000) return -1;
        int first = Integer.MAX_VALUE, second = first, third = first;
        int layer = width * depth;
        // Rank each horizontal layer independently. The four low-order tie bits
        // encode reverse vanilla traversal order (X, then Y, then Z).
        for (int i = 0; i < 3; i++) {
            int row = base + (i - 1) * layer;
            int a = candidate(cells, row, x, y, z, 11 - 2 * i);
            int b = candidate(cells, row + width, x, y, z, 10 - 2 * i);
            int c = candidate(cells, row + 1, x, y, z, 5 - 2 * i);
            int d = candidate(cells, row + width + 1, x, y, z, 4 - 2 * i);
            if (((a | b | c | d) >>> 25) != 0) return -1;
            int low = Math.min(a, b), high = Math.max(a, b);
            int left = Math.min(c, d), right = Math.max(c, d);
            int best = Math.min(low, left);
            int mid = Math.max(low, left), other = Math.min(high, right);
            int next = Math.min(mid, other), last = Math.max(mid, other);
            // Third of two sorted triples: take 0, 1, 2 or 3 from the new triple.
            third = Math.min(Math.min(last, third), Math.min(Math.max(first, next), Math.max(second, best)));
            second = Math.min(Math.max(first, best), Math.min(second, next));
            first = Math.min(first, best);
        }
        return pack(first) | pack(second) << 21 | pack(third) << 42;
    }

    private static int candidate(long[] cells, int index, int x, int y, int z, int order) {
        long point = cells[index];
        if (point == Long.MAX_VALUE) return -1;
        int a = BlockPos.m_121983_(point) - x;
        int b = BlockPos.m_122008_(point) - y;
        int c = BlockPos.m_122015_(point) - z;
        int distance = a * a + b * b + c * c;
        return distance << 14 | order << 10 | index;
    }

    private static long pack(int candidate) {
        return (candidate >>> 14) << 10 | (candidate & 1023);
    }
    // Access the protected vanilla table without constructing a sampler or consuming RNG.
    private static abstract class Gradients extends net.minecraft.world.level.levelgen.synth.SimplexNoise {
        static final double[] TABLE = flatten();

        private Gradients(net.minecraft.util.RandomSource random) {
            super(random);
        }

        private static double[] flatten() {
            var table = new double[16 * 4];
            for (int i = 0; i < 16; i++)
                for (int j = 0; j < 3; j++) table[i * 4 + j] = f_75453_[i][j];
            return table;
        }
    }

    public static int cell(int coordinate, int size) {
        if (!ENABLED) return Math.floorDiv(coordinate, size);
        if (size == 16) return coordinate >> 4;
        // Complement negative values before and after division, including Integer.MIN_VALUE.
        int sign = coordinate >> 31;
        return ((coordinate ^ sign) / size) ^ sign;
    }

    public static int interval(float[] knots, float value) {
        int low = 0, high = knots.length;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (value < knots[mid]) high = mid;
            else low = mid + 1;
        }
        return low - 1;
    }

    public static double dot(int hash, double x, double y, double z) {
        var table = Gradients.TABLE;
        int index = (hash & 15) << 2;
        return table[index] * x + table[index + 1] * y + table[index + 2] * z;
    }
}
