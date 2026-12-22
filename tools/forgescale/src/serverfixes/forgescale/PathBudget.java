package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Path;

// Caps the time spent refreshing paths that mobs are still walking. Once a tick's searches have used
// the budget, a mob chasing an entity keeps its unfinished path and tries again later. A mob without
// a usable path always searches. Only the server thread is counted or deferred.
public final class PathBudget {
    static final long NANOS = Long.getLong("forgescale.pathBudgetMicros", 0) * 1000;
    // How far the target may be from where the kept path leads, in blocks along the three axes.
    static final int REACH = 8;

    private static Thread owner;
    private static long spent, deferred;

    static void start() {
        owner = Thread.currentThread();
        spent = deferred = 0;
    }

    static void tick() {
        spent = 0;
    }

    static void spend(long nanos) {
        if (Thread.currentThread() == owner) spent += nanos;
    }

    // Called from the PathNavigation hook just before a new search.
    public static boolean keep(Path path, Set<BlockPos> targets, boolean chasing) {
        if (NANOS <= 0 || !chasing || path == null || Thread.currentThread() != owner || spent < NANOS
                || path.m_77392_()) return false;
        BlockPos goal = path.m_77406_();
        for (BlockPos target : targets) {
            if (Math.abs(target.m_123341_() - goal.m_123341_()) + Math.abs(target.m_123342_() - goal.m_123342_())
                    + Math.abs(target.m_123343_() - goal.m_123343_()) <= REACH) {
                deferred++;
                return true;
            }
        }
        return false;
    }

    static long drain() {
        long count = deferred;
        deferred = 0;
        return count;
    }

    static void report() {
        if (NANOS > 0) LogUtils.getLogger().info("ForgeScale path budget: deferred={}", drain());
    }
}
