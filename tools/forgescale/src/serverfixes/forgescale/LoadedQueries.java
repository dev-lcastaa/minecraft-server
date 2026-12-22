package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class LoadedQueries implements BlockGetter {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.loadedQueries");
    private static ChunkPrefetch prefetch;
    private static int scpSkipped, waystoneSkipped;
    private final LevelHeightAccessor heights;
    private final BiFunction<Integer, Integer, BlockGetter> lookup;
    private BlockGetter last;
    private int lastX, lastZ;

    LoadedQueries(LevelHeightAccessor heights, BiFunction<Integer, Integer, BlockGetter> lookup) {
        this.heights = heights;
        this.lookup = lookup;
    }

    static void reset(ChunkPrefetch engine) {
        prefetch = engine;
        scpSkipped = waystoneSkipped = 0;
    }

    static void report() {
        if (ENABLED) LogUtils.getLogger().info("ForgeScale unavailable rays: scp151={} waystone={}",
            scpSkipped, waystoneSkipped);
        scpSkipped = waystoneSkipped = 0;
    }

    public static BlockHitResult clip(Level level, ClipContext ray, boolean waystone) {
        if (!ENABLED || !(level instanceof ServerLevel server)) return level.m_45547_(ray);
        var view = new LoadedQueries(server, (x, z) -> {
            var chunk = server.m_7726_().m_7131_(x, z);
            if (prefetch != null) prefetch.observe(server, x, z, chunk != null);
            return chunk;
        });
        BlockHitResult result = view.trace(ray, waystone);
        // The overlay reads the endpoint's block before testing for a miss.
        return result != null && result.m_6662_() == HitResult.Type.BLOCK ? result : null;
    }

    public static BlockHitResult repeat(Level level, ClipContext ray, BlockHitResult first) {
        return ENABLED && level instanceof ServerLevel ? first : level.m_45547_(ray);
    }

    BlockHitResult trace(ClipContext ray, boolean waystone) {
        try {
            return m_45547_(ray);
        } catch (Unavailable missing) {
            if (waystone) waystoneSkipped++;
            else scpSkipped++;
            return null;
        }
    }

    // Abort at the first unknown block, including neighbor reads by shape calculations.
    // Treating missing terrain as air would allow hits through unloaded obstacles.
    private static final class Unavailable extends RuntimeException {
        private Unavailable() { super(null, null, false, false); }
    }

    private BlockGetter chunk(BlockPos pos) {
        int x = pos.m_123341_() >> 4, z = pos.m_123343_() >> 4;
        if (last == null || x != lastX || z != lastZ) {
            last = lookup.apply(x, z);
            if (last == null) throw new Unavailable();
            lastX = x;
            lastZ = z;
        }
        return last;
    }

    @Override public BlockState m_8055_(BlockPos pos) { return chunk(pos).m_8055_(pos); }
    @Override public FluidState m_6425_(BlockPos pos) { return chunk(pos).m_6425_(pos); }
    @Override public BlockEntity m_7702_(BlockPos pos) { return chunk(pos).m_7702_(pos); }
    @Override public int m_141928_() { return heights.m_141928_(); }
    @Override public int m_141937_() { return heights.m_141937_(); }
}
