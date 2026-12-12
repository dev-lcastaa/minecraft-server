package serverfixes.overhaul;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

public final class VaultController {
    private VaultController() {}

    public static BlockEntity getBlockEntityIfLoaded(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return level.m_7702_(pos);
        if (server.m_151570_(pos)) return null;

        // Use getChunkNow and read the returned chunk directly: Level.getBlockEntity can wait for chunk generation.
        LevelChunk chunk = server.m_7726_().m_7131_(
                SectionPos.m_123171_(pos.m_123341_()), SectionPos.m_123171_(pos.m_123343_()));
        return chunk == null ? null : chunk.m_5685_(pos, LevelChunk.EntityCreationType.IMMEDIATE);
    }
}
