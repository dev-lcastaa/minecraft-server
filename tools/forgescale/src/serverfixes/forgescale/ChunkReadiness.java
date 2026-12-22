package serverfixes.forgescale;

import com.mojang.datafixers.util.Either;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.chunk.ChunkAccess;

// Server-thread only. Look up the FULL future after vanilla has propagated our ticket.
public interface ChunkReadiness {
    CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> forgescale$requestFull(int x, int z);
}
