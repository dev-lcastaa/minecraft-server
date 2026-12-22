package serverfixes.forgescale;

public final class TerrainMath {
    public static final boolean FAST_WRAP = Boolean.getBoolean("forgescale.fastWrap");
    public static final boolean ENABLED = Boolean.getBoolean("forgescale.terrainMath");
    public static final boolean AQUIFER_INDICES = Boolean.getBoolean("forgescale.aquiferIndices");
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
