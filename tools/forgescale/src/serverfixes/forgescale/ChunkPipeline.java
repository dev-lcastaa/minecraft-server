package serverfixes.forgescale;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.world.level.chunk.ChunkStatus;

public final class ChunkPipeline {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.chunkTrace");
    private static volatile ChunkPipeline current;
    private final ConcurrentHashMap<String, Timing> stages = new ConcurrentHashMap<>();
    private final Timing workers = timing("workerRun");
    private final Timing worldgen = timing("worldgenRun");
    private long start = System.nanoTime();

    static ChunkPipeline start() {
        current = ENABLED ? new ChunkPipeline() : null;
        return current;
    }

    static void stop() {
        current = null;
    }

    record Sample(long completed, long failed, long total, long max, int active, int peak) {}

    static final class Timing {
        private long completed, failed, total, max;
        private int active, peak;
        private long taskTime, lastChange;

        // Integrate concurrent task lifetimes, including tasks spanning a synchronous wait.
        synchronized long occupancy() {
            long now = System.nanoTime();
            taskTime += (now - lastChange) * active;
            lastChange = now;
            return taskTime;
        }

        synchronized void begin() {
            occupancy();
            peak = Math.max(peak, ++active);
        }

        synchronized void finish(long elapsed, boolean success) {
            occupancy();
            active--;
            if (success) completed++;
            else failed++;
            total += elapsed;
            max = Math.max(max, elapsed);
        }

        synchronized Sample drain() {
            var result = new Sample(completed, failed, total, max, active, peak);
            completed = failed = total = max = 0;
            peak = active;
            return result;
        }
    }

    Timing timing(String name) {
        return stages.computeIfAbsent(name, key -> new Timing());
    }

    public static long begin() {
        return current == null ? 0 : System.nanoTime();
    }

    public static long workerTime() {
        var pipeline = current;
        return pipeline == null ? 0 : pipeline.workers.occupancy();
    }

    public static long worldgenTime() {
        var pipeline = current;
        return pipeline == null ? 0 : pipeline.worldgen.occupancy();
    }

    public static void full(CompletableFuture<?> future, long started, ChunkStatus status) {
        if (started != 0 && status == ChunkStatus.f_62326_) observe(future, started, "full");
    }

    public static void generate(CompletableFuture<?> future, long started, ChunkStatus status) {
        if (started != 0) observe(future, started, "generate/" + status);
    }

    // Keep the original future: cancellation, exception propagation and vanilla joins must not change.
    public static void observe(CompletableFuture<?> future, long started, String stage) {
        var pipeline = current;
        if (pipeline == null || started == 0) return;
        var timing = pipeline.timing(stage);
        timing.begin();
        future.whenComplete((value, error) -> timing.finish(System.nanoTime() - started,
            error == null && (!(value instanceof Either<?, ?> result) || result.left().isPresent())));
    }

    public static Executor dispatch(Executor vanilla, String lane) {
        var pipeline = current;
        if (pipeline == null) return vanilla;
        var queue = pipeline.timing(lane + "Queue");
        var run = pipeline.timing(lane + "Run");
        return task -> {
            class Dispatch implements Runnable {
                final long submitted = System.nanoTime();
                boolean started;

                @Override public void run() {
                    started = true;
                    long now = System.nanoTime();
                    queue.finish(now - submitted, true);
                    run.begin();
                    boolean success = false;
                    try {
                        task.run();
                        success = true;
                    } finally {
                        run.finish(System.nanoTime() - now, success);
                    }
                }
            }
            var dispatch = new Dispatch();
            queue.begin();
            try {
                vanilla.execute(dispatch);
            } catch (RejectedExecutionException rejected) {
                if (!dispatch.started) queue.finish(System.nanoTime() - dispatch.submitted, false);
                throw rejected;
            }
        };
    }

    static void report() {
        var pipeline = current;
        if (pipeline == null) return;
        long now = System.nanoTime();
        long elapsed = now - pipeline.start;
        pipeline.start = now;
        pipeline.stages.forEach((name, timing) -> {
            var sample = timing.drain();
            long count = sample.completed() + sample.failed();
            if (count == 0 && sample.active() == 0) return;
            LogUtils.getLogger().info("ForgeScale pipeline stage={} windowMs={} completed={} failed={} "
                    + "meanUs={} maxUs={} active={} peak={}", name, elapsed / 1_000_000,
                sample.completed(), sample.failed(), sample.total() / Math.max(1, count) / 1000,
                sample.max() / 1000, sample.active(), sample.peak());
        });
    }
}
