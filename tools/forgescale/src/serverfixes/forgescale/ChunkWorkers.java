package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.concurrent.Executor;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;

public final class ChunkWorkers implements AutoCloseable {
    private static volatile ChunkWorkers current;
    private final ThreadPoolExecutor pool;
    private final String lane;
    private final Semaphore slots;
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicInteger fallback = new AtomicInteger();
    private final AtomicInteger backlog = new AtomicInteger();

    // Only tag executors originating in the server's dependency-gated ChunkMap path.
    record Source(ChunkWorkers owner, Executor original, boolean urgent, ChunkPriority priority) implements Executor {
        @Override public void execute(Runnable task) {
            original.execute(task);
        }
    }

    record Job(long rank, long order, Runnable task) implements Runnable, Comparable<Job> {
        @Override public int compareTo(Job other) {
            int priority = Long.compare(rank, other.rank);
            return priority == 0 ? Long.compare(order, other.order) : priority;
        }

        @Override public void run() {
            task.run();
        }
    }

    ChunkWorkers(int threads, int capacity) {
        this(threads, capacity, "terrain");
    }

    ChunkWorkers(int threads, int capacity, String lane) {
        this.lane = lane;
        slots = new Semaphore(capacity);
        var ids = new AtomicInteger();
        pool = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS,
            new PriorityBlockingQueue<>(), job -> {
                var thread = new Thread(job, "ForgeScale " + lane + " " + ids.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            });
        pool.allowCoreThreadTimeOut(true);
    }

    static ChunkWorkers start() {
        if (Boolean.getBoolean("forgescale.parallelChunks")) {
            int threads = Integer.parseInt(System.getProperty("forgescale.terrainWorkers", "2"));
            if (threads < 1 || threads > 4) throw new IllegalArgumentException("terrainWorkers must be 1..4");
            current = new ChunkWorkers(threads, 32);
        }
        LogUtils.getLogger().info("ForgeScale terrain workers={}", current == null ? 0 : current.pool.getMaximumPoolSize());
        return current;
    }

    static void stop() {
        var workers = current;
        current = null;
        if (workers != null) workers.close();
    }

    static void report() {
        var workers = current;
        if (workers != null) LogUtils.getLogger().info("ForgeScale terrain fallback={}", workers.fallback.getAndSet(0));
    }

    public static Executor tag(Executor vanilla, ChunkHolder holder, ChunkStatus status, ServerLevel level) {
        var workers = current;
        if (workers == null) return vanilla;
        boolean supplier = status == ChunkStatus.f_62317_ || status == ChunkStatus.f_62318_;
        boolean extra = WorldgenDispatcher.EXPANDED && (status == ChunkStatus.f_62315_ || status == ChunkStatus.f_62316_
            || status == ChunkStatus.f_279614_ || status == ChunkStatus.f_62323_ || status == ChunkStatus.f_62326_);
        if (!supplier && !(ChunkPriority.ENABLED && (status == ChunkStatus.f_62319_ || extra))) return vanilla;
        var pos = holder.m_140092_();
        var priority = ChunkPriority.ENABLED
            ? ChunkPriority.forStage(level, pos.f_45578_, pos.f_45579_, status) : null;
        return new Source(workers, vanilla, holder.m_140093_() <= ChunkLevel.m_287141_(ChunkStatus.f_62326_), priority);
    }

    public static Executor route(Executor original, Executor dispatcher, ChunkAccess chunk, boolean release) {
        if (!(dispatcher instanceof Source source) || source.owner != current ||
                chunk.getClass() != ProtoChunk.class || chunk.m_187675_() || chunk.m_183376_() != null)
            return original;
        return source.owner.executor(original, source.urgent, release, source.priority);
    }

    Executor executor(Executor original, boolean urgent, boolean release) {
        return executor(original, urgent, release, null);
    }

    private Executor executor(Executor original, boolean urgent, boolean release, ChunkPriority priority) {
        // Bound overtaking: unlock sections first, then FULL requests, without starving older work.
        int bonus = release ? 16 : urgent ? 8 : 0;
        return task -> {
            if (!submit(task, release || priority == null ? bonus : priority.bonus(bonus))) {
                fallback.incrementAndGet();
                original.execute(task);
            }
        };
    }

    boolean submit(Runnable task, int bonus) {
        if (!slots.tryAcquire()) return false;
        Executor traced = ChunkPipeline.dispatch(job -> {
            long order = sequence.getAndIncrement();
            if (AdaptiveWorkers.ENABLED) backlog.accumulateAndGet(pool.getQueue().size(), Math::max);
            pool.execute(new Job(order - bonus, order, () -> {
                try {
                    job.run();
                } finally {
                    slots.release();
                }
            }));
        }, lane);
        try {
            traced.execute(task);
            return true;
        } catch (RejectedExecutionException stopped) {
            slots.release();
            if (!pool.isShutdown()) throw stopped;
            return false;
        }
    }

    int threads() {
        return pool.getCorePoolSize();
    }

    int pressure() {
        return Math.max(backlog.getAndSet(0), pool.getQueue().size());
    }

    void resize(int size) {
        if (size > threads()) pool.setMaximumPoolSize(size);
        pool.setCorePoolSize(size);
        pool.setMaximumPoolSize(size);
    }

    @Override public void close() {
        // Accepted tasks own vanilla futures and potentially locked sections. Never cancel them.
        pool.shutdown();
    }
}
