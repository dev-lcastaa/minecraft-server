package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.Util;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;

// One writer per level from initial spawn through shutdown, independent of the
// lifetime of ForgeScale's optional worker pools. Idle lanes retain no level.
public final class GenerationLane {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.worldgenDispatcher")
        && Boolean.getBoolean("forgescale.generationLanes");
    static final boolean PRESSURE = ENABLED && Boolean.getBoolean("forgescale.generationPressure");
    private static final WeakHashMap<ServerLevel, GenerationLane> levels = new WeakHashMap<>();
    private static final AtomicInteger submitted = new AtomicInteger(), peak = new AtomicInteger();
    private static final AtomicInteger bypasses = new AtomicInteger();
    private static final ConcurrentHashMap<ChunkStatus, AtomicInteger> stages = new ConcurrentHashMap<>();
    private final Executor executor;
    private final WorldgenDispatcher.Turns queue = new WorldgenDispatcher.Turns(
        WorldgenDispatcher.START_TURNS, bypasses, null);
    private volatile int depth;
    private volatile boolean running;

    GenerationLane(Executor executor) {
        this.executor = executor;
    }

    public static Executor route(Executor vanilla, ServerLevel level, ChunkHolder holder, ChunkStatus status) {
        if (!ENABLED) return vanilla;
        GenerationLane lane;
        synchronized (levels) {
            lane = levels.computeIfAbsent(level, ignored -> new GenerationLane(Util.m_183991_()));
        }
        var pos = holder.m_140092_();
        var priority = ChunkPriority.ENABLED
            ? ChunkPriority.forStage(level, pos.f_45578_, pos.f_45579_, status) : null;
        boolean finish = status == ChunkStatus.f_62322_ || status == ChunkStatus.f_62324_
            || status == ChunkStatus.f_62323_ || status == ChunkStatus.f_62326_;
        int bonus = (holder.m_140093_() <= ChunkLevel.m_287141_(ChunkStatus.f_62326_) ? 8 : 0)
            + (finish ? 2 : 0);
        return task -> {
            lane.submit(task, bonus, priority);
            stages.computeIfAbsent(status, ignored -> new AtomicInteger()).incrementAndGet();
        };
    }

    public static boolean busy(boolean vanilla, ServerLevel level) {
        if (vanilla || !ENABLED) return vanilla;
        synchronized (levels) {
            var lane = levels.get(level);
            return lane != null && lane.running;
        }
    }

    static int backlog() {
        if (!PRESSURE) return 0;
        int max = 0;
        synchronized (levels) {
            for (var lane : levels.values()) max = Math.max(max, lane.depth);
        }
        return max;
    }

    static void report() {
        if (!ENABLED) return;
        var counts = new java.util.TreeMap<String, Integer>();
        stages.forEach((status, count) -> counts.put(status.toString(), count.getAndSet(0)));
        LogUtils.getLogger().info("ForgeScale generation lanes: submitted={} peakQueued={} bypasses={} stages={}",
            submitted.getAndSet(0), peak.getAndSet(0), bypasses.getAndSet(0), counts);
    }

    synchronized void submit(Runnable task, int bonus, ChunkPriority priority) {
        queue.enqueue(task, bonus, priority);
        depth = queue.size();
        peak.accumulateAndGet(depth, Math::max);
        if (!running) {
            running = true;
            try {
                executor.execute(this::drain);
            } catch (RejectedExecutionException failure) {
                // No other producer can enqueue behind a rejected first launch.
                if (running) {
                    queue.claim();
                    depth = 0;
                    running = false;
                }
                throw failure;
            }
        }
        submitted.incrementAndGet();
    }

    private void drain() {
        try {
            // Yield the shared background pool between small batches.
            for (int i = 0; i < 4; i++) {
                var task = next();
                if (task == null) break;
                task.run();
            }
        } finally {
            if (!resume()) drainLocally();
        }
    }

    private synchronized Runnable next() {
        if (queue.size() == 0) return null;
        var task = queue.claim(ChunkPrefetch.RESERVE);
        depth = queue.size();
        return task;
    }

    private synchronized boolean resume() {
        if (queue.size() == 0) {
            running = false;
            return true;
        }
        try {
            executor.execute(this::drain);
            return true;
        } catch (RejectedExecutionException stopped) {
            LogUtils.getLogger().warn("ForgeScale draining accepted generation tasks during shutdown: {}", stopped.getMessage());
            return false;
        }
    }

    private void drainLocally() {
        while (true) {
            Runnable job;
            synchronized (this) {
                job = next();
                if (job == null) {
                    running = false;
                    return;
                }
            }
            try {
                job.run();
            } catch (RuntimeException failure) {
                LogUtils.getLogger().error("ForgeScale generation task failed during shutdown", failure);
            }
        }
    }
}
