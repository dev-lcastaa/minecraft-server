package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.LinkedHashMap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

public final class HeightCache {
    private static volatile HeightCache current;
    private final LinkedHashMap<Key, Integer> heights = new LinkedHashMap<>(256, 0.75f, true);
    private long hits, misses, checks, evictions;
    private int untilCheck;

    public record Key(HeightCache owner, NoiseBasedChunkGenerator generator, RandomState random,
            Heightmap.Types type, int minY, int height, int x, int z) {}

    static void start() {
        current = Boolean.getBoolean("forgescale.heightCache") ? new HeightCache() : null;
        LogUtils.getLogger().info("ForgeScale height cache={}", current != null);
    }

    static void stop() {
        current = null;
    }

    static void report() {
        var cache = current;
        if (cache == null) return;
        synchronized (cache) {
            LogUtils.getLogger().info("ForgeScale height cache: hits={} misses={} checks={} evictions={} size={}",
                cache.hits, cache.misses, cache.checks, cache.evictions, cache.heights.size());
            cache.hits = cache.misses = cache.checks = cache.evictions = 0;
        }
    }

    static boolean active() { return current != null; }

    public static Key key(NoiseBasedChunkGenerator generator, int x, int z, Heightmap.Types type,
            LevelHeightAccessor bounds, RandomState random) {
        var cache = current;
        if (cache != null && StartColumns.ENABLED) StartColumns.observe(x, z, type);
        return cache == null ? null : new Key(cache, generator, random, type,
            bounds.m_141937_(), bounds.m_141928_(), x, z);
    }

    public static Integer lookup(Key key) {
        if (key == null) return null;
        var cache = key.owner;
        synchronized (cache) {
            if (cache != current) return null;
            var value = cache.heights.get(key);
            if (value == null) {
                cache.misses++;
                return null;
            }
            // Recalculate the first repeated height and one in every 64 thereafter.
            if (cache.untilCheck-- == 0) {
                cache.untilCheck = 63;
                cache.checks++;
                return null;
            }
            cache.hits++;
            return value;
        }
    }

    public static int store(int height, Key key) {
        if (key == null) return height;
        var cache = key.owner;
        synchronized (cache) {
            if (cache != current) return height;
            var previous = cache.heights.putIfAbsent(key, height);
            if (previous != null && previous != height) {
                current = null;
                LogUtils.getLogger().error("ForgeScale height mismatch at {},{} {}: cached={} actual={}; cache disabled",
                    key.x, key.z, key.type, previous, height);
            } else if (cache.heights.size() > 8192) {
                cache.heights.remove(cache.heights.keySet().iterator().next());
                cache.evictions++;
            }
        }
        return height;
    }
}
