package serverfixes.forgescale;

// A half-generated chunk keeps its NoiseChunk, the scratch data for shaping terrain, until the chunk
// itself is collected. Nothing reads it once features are placed, and anything that holds on to such
// chunks (a per-thread cache keyed by chunk, for one) otherwise pins all of it. Vanilla rebuilds it
// on demand, so dropping it changes no result.
public final class NoiseRelease {
    public static final boolean ENABLED = Boolean.getBoolean("forgescale.releaseNoise");
}
