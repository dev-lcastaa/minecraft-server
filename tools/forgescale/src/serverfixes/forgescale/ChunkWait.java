package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerChunkCache;

public final class ChunkWait {
    public static void record(long start, long workerStart, long worldgenStart, ServerChunkCache cache, int x, int z) {
        long elapsed = System.nanoTime() - start;
        String forecast = elapsed >= 250_000_000L ? ChunkPriority.forecast() : null;
        if (ChunkPriority.ENABLED) ChunkPriority.resume();
        if (elapsed < 250_000_000L) return;
        long workerTime = ChunkPipeline.workerTime() - workerStart;
        long worldgenTime = ChunkPipeline.worldgenTime() - worldgenStart;
        String callers = StackWalker.getInstance().walk(frames -> frames.skip(2)
            .filter(frame -> !frame.getClassName().contains("$$Lambda"))
            // Deep enough to reach who moved the entity through mod movement wrappers.
            .limit(40).map(frame -> frame.getClassName() + "." + frame.getMethodName())
            .collect(Collectors.joining(" <- ")));
        LogUtils.getLogger().warn("ForgeScale chunk wait (ms): {} dimension={} chunk={},{} workerTaskMs={} worldgenTaskMs={} forecast={} callers={}",
            elapsed / 1_000_000, cache.f_8329_.m_46472_().m_135782_(), x, z,
            ChunkPipeline.ENABLED ? workerTime / 1_000_000 : "off",
            ChunkPipeline.ENABLED ? worldgenTime / 1_000_000 : "off", forecast, callers);
    }
}
