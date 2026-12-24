package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

// Spatial jobs own chunk footprints: a job may run beside another only if neither writes what the
// other reads or writes. Anything without a known footprint remains exclusive.
public final class GenerationLane {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.worldgenDispatcher")
        && Boolean.getBoolean("forgescale.generationLanes");
    static final boolean PRESSURE = ENABLED && Boolean.getBoolean("forgescale.generationPressure");
    static final boolean REGIONS = ENABLED && Boolean.getBoolean("forgescale.parallelRegions");
    static final boolean BACKFILL = REGIONS && Boolean.getBoolean("forgescale.regionBackfill");
    static final boolean PIPELINE = REGIONS && Boolean.getBoolean("forgescale.concurrentPipeline");
    static final boolean PARALLEL_STARTS = PIPELINE
        && Boolean.parseBoolean(System.getProperty("forgescale.parallelStarts", "true"));
    static final int PARALLELISM = PIPELINE ? parallelism() : 4;
    // Jobs in the same group never overlap, but they may run beside any non-conflicting spatial job.
    static final int SPAWN_GROUP = 1, START_GROUP = 2;
    private static final Footprint CENTER = new Footprint(0, 0, 0);
    // FEATURES writes the 3x3 square (WorldGenRegion cutoff 1); reads extend one ring further.
    private static final Footprint FEATURES = new Footprint(1, 2, 0);
    private static final Footprint SPAWN = new Footprint(0, 0, SPAWN_GROUP);
    private static final Footprint SERIAL_STARTS = new Footprint(0, 0, START_GROUP);
    private static final AtomicInteger executing = new AtomicInteger(), executingPeak = new AtomicInteger();
    private static final AtomicLong busyNanos = new AtomicLong(), windowStart = new AtomicLong(System.nanoTime());
    private static final WeakHashMap<ServerLevel, GenerationLane> levels = new WeakHashMap<>();
    private static final AtomicInteger submitted = new AtomicInteger(), peak = new AtomicInteger();
    private static final AtomicInteger bypasses = new AtomicInteger(), conflictWaits = new AtomicInteger();
    private static final AtomicInteger spatial = new AtomicInteger(), exclusive = new AtomicInteger();
    private static final AtomicInteger concurrentPeak = new AtomicInteger();
    private static final ConcurrentHashMap<ChunkStatus, AtomicInteger> stages = new ConcurrentHashMap<>();

    record Footprint(int write, int read, int group) {
        static Footprint square(int radius) {
            return radius < 0 ? null : new Footprint(radius, radius, 0);
        }
    }

    private record Job(long order, Runnable task, int bonus, ChunkPriority priority,
            int x, int z, int write, int read, int group, Executor target, Executor fallback) {
        boolean spatial() { return write >= 0; }
    }

    private final Executor executor;
    private final boolean backfill;
    private boolean concurrent = true;
    private final int parallelism;
    private final ArrayList<Job> pending = new ArrayList<>(512);
    private final ArrayDeque<Job> overflow = new ArrayDeque<>();
    private final ArrayList<Job> active = new ArrayList<>(PARALLELISM);
    private final ArrayDeque<Job> fallback = new ArrayDeque<>();
    private final ArrayDeque<Job> claimedFallback = new ArrayDeque<>();
    private long sequence;
    private long backfillBarrier = Long.MAX_VALUE;
    private int backfilled;
    private int turns, depth;
    private boolean fallbackMode, fallbackRunning;

    GenerationLane(Executor executor) {
        this(executor, BACKFILL);
    }

    GenerationLane(Executor executor, boolean backfill) {
        this(executor, backfill, PARALLELISM);
    }

    GenerationLane(Executor executor, boolean backfill, int parallelism) {
        this.executor = executor;
        this.backfill = backfill;
        this.parallelism = parallelism;
    }

    private static int parallelism() {
        int fallback = Math.max(4, Runtime.getRuntime().availableProcessors() - 2);
        int value = Integer.getInteger("forgescale.generationParallelism", fallback);
        if (value < 1 || value > 32) throw new IllegalArgumentException("generationParallelism must be 1..32");
        return value;
    }

    public static Executor route(Executor vanilla, ServerLevel level, ChunkHolder holder, ChunkStatus status) {
        if (!ENABLED) return vanilla;
        return routeTo(null, null, level, holder, status);
    }

    static Executor routeTo(Executor target, Executor fallback, ServerLevel level,
            ChunkHolder holder, ChunkStatus status) {
        if (!ENABLED) return target;
        GenerationLane lane;
        synchronized (levels) {
            lane = levels.computeIfAbsent(level, GenerationLane::open);
        }
        var owner = target == null ? lane.executor : target;
        var fallbackExecutor = fallback == null ? lane.executor : fallback;
        var pos = holder.m_140092_();
        var priority = ChunkPriority.ENABLED
            ? ChunkPriority.forStage(level, pos.f_45578_, pos.f_45579_, status) : null;
        boolean finish = status == ChunkStatus.f_62322_ || status == ChunkStatus.f_62324_
            || status == ChunkStatus.f_62323_ || status == ChunkStatus.f_62326_;
        int bonus = (holder.m_140093_() <= ChunkLevel.m_287141_(ChunkStatus.f_62326_) ? 8 : 0)
            + (finish ? 2 : 0);
        var footprint = !lane.concurrent ? null
            : PIPELINE ? footprint(status) : REGIONS ? Footprint.square(spatialRadius(status)) : null;
        return task -> {
            lane.submit(task, bonus, priority, pos.f_45578_, pos.f_45579_, footprint, owner, fallbackExecutor);
            stages.computeIfAbsent(status, ignored -> new AtomicInteger()).incrementAndGet();
        };
    }

    private static GenerationLane open(ServerLevel level) {
        var lane = new GenerationLane(Util.m_183991_());
        var generator = level.m_7726_().m_8481_().getClass();
        lane.concurrent = concurrentSafe(generator);
        LogUtils.getLogger().info("ForgeScale generation in {} concurrent={} generator={}",
            level.m_46472_().m_135782_(), lane.concurrent, generator.getName());
        return lane;
    }

    // Vanilla runs one generation step at a time per dimension, so a custom generator may keep
    // unsynchronized state. Only the exact vanilla classes are known to tolerate overlap.
    static boolean concurrentSafe(Class<?> generator) {
        return generator == NoiseBasedChunkGenerator.class || generator == FlatLevelSource.class;
    }

    static Executor background() {
        return Util.m_183991_();
    }

    static int spatialRadius(ChunkStatus status) {
        if (status != ChunkStatus.f_62317_ && status != ChunkStatus.f_62318_
                && status != ChunkStatus.f_62319_ && status != ChunkStatus.f_62320_
                && status != ChunkStatus.f_62322_) return -1;
        int radius = status.m_62488_();
        return radius >= 0 && radius <= 8 ? radius : -1;
    }

    // Every routed vanilla stage except FEATURES writes only its center chunk, and the neighbor data
    // it reads was finished by an earlier status that ChunkMap requires before admission.
    static Footprint footprint(ChunkStatus status) {
        if (status == ChunkStatus.f_62322_) return FEATURES;
        if (status == ChunkStatus.f_62324_) return SPAWN;
        if (status == ChunkStatus.f_62315_) return PARALLEL_STARTS ? CENTER : SERIAL_STARTS;
        if (status == ChunkStatus.f_62316_ || status == ChunkStatus.f_62317_ || status == ChunkStatus.f_62318_
                || status == ChunkStatus.f_62319_ || status == ChunkStatus.f_62320_ || status == ChunkStatus.f_279614_
                || status == ChunkStatus.f_62323_ || status == ChunkStatus.f_62326_) return CENTER;
        return null;
    }

    public static boolean busy(boolean vanilla, ServerLevel level) {
        if (vanilla || !ENABLED) return vanilla;
        synchronized (levels) {
            var lane = levels.get(level);
            return lane != null && lane.busy();
        }
    }

    static int backlog() {
        if (!PRESSURE) return 0;
        int max = 0;
        synchronized (levels) {
            for (var lane : levels.values()) max = Math.max(max, lane.depth());
        }
        return max;
    }

    static void report() {
        if (!ENABLED) return;
        var counts = new java.util.TreeMap<String, Integer>();
        stages.forEach((status, count) -> counts.put(status.toString(), count.getAndSet(0)));
        long now = System.nanoTime(), elapsed = Math.max(1, now - windowStart.getAndSet(now));
        LogUtils.getLogger().info("ForgeScale generation lanes: submitted={} peakQueued={} bypasses={} "
                + "spatial={} exclusive={} conflictWaits={} concurrentPeak={} executingPeak={} "
                + "avgExecuting={} stages={}",
            submitted.getAndSet(0), peak.getAndSet(0), bypasses.getAndSet(0), spatial.getAndSet(0),
            exclusive.getAndSet(0), conflictWaits.getAndSet(0), concurrentPeak.getAndSet(0),
            executingPeak.getAndSet(executing.get()),
            String.format("%.2f", busyNanos.getAndSet(0) / (double) elapsed), counts);
    }

    void submit(Runnable task, int bonus, ChunkPriority priority) {
        submit(task, bonus, priority, 0, 0, null, executor, executor);
    }

    void submit(Runnable task, int bonus, ChunkPriority priority, int x, int z, int radius) {
        submit(task, bonus, priority, x, z, Footprint.square(radius), executor, executor);
    }

    void submit(Runnable task, int bonus, ChunkPriority priority, int x, int z, Footprint footprint) {
        submit(task, bonus, priority, x, z, footprint, executor, executor);
    }

    private void submit(Runnable task, int bonus, ChunkPriority priority, int x, int z,
            Footprint footprint, Executor target, Executor fallbackExecutor) {
        var launches = new ArrayList<Job>();
        boolean drainFallback;
        synchronized (this) {
            if (fallbackMode) throw new RejectedExecutionException("Generation lane executor has shut down");
            var job = footprint == null
                ? new Job(sequence++, task, bonus, priority, x, z, -1, -1, 0, target, fallbackExecutor)
                : new Job(sequence++, task, bonus, priority, x, z, footprint.write, footprint.read,
                    footprint.group, target, fallbackExecutor);
            enqueue(job);
            depth = pending.size() + overflow.size();
            peak.accumulateAndGet(depth, Math::max);
            submitted.incrementAndGet();
            prepare(launches);
            drainFallback = beginFallback();
        }
        dispatch(launches);
        if (drainFallback) drainFallback();
    }

    private void enqueue(Job job) {
        if (pending.size() < 512) pending.add(job);
        else overflow.addLast(job);
    }

    private boolean busy() {
        synchronized (this) {
            return !active.isEmpty() || !pending.isEmpty() || !overflow.isEmpty()
                || !fallback.isEmpty() || !claimedFallback.isEmpty();
        }
    }

    private int depth() {
        synchronized (this) {
            return pending.size() + overflow.size();
        }
    }

    private void prepare(ArrayList<Job> launches) {
        if (fallbackMode) return;
        while (active.size() < parallelism) {
            long serialBarrier = Long.MAX_VALUE;
            for (var job : pending) if (!job.spatial()) serialBarrier = Math.min(serialBarrier, job.order);
            if (serialBarrier != backfillBarrier) {
                backfillBarrier = serialBarrier;
                backfilled = 0;
            }
            // Fill spare slots while an exclusive job already has to wait, then let the lane drain.
            boolean refill = backfill && !active.isEmpty() && backfilled < parallelism - 1;
            int best = -1, urgent = -1, highest = 21;
            long rank = Long.MAX_VALUE;
            boolean reserved = WorldgenDispatcher.START_TURNS && (turns & 3) == 0;
            boolean blocked = false;
            for (int i = 0; i < pending.size(); i++) {
                var job = pending.get(i);
                if (!refill && job.order > serialBarrier && job.spatial()) continue;
                if (!available(job)) {
                    blocked = true;
                    continue;
                }
                int boost = job.priority == null ? job.bonus : job.priority.rankBonus(job.bonus);
                if (reserved && boost > highest) {
                    urgent = i;
                    highest = boost;
                }
                if (job.order - boost < rank) {
                    best = i;
                    rank = job.order - boost;
                }
            }
            if (urgent >= 0 && urgent != best) best = urgent;
            if (best < 0) {
                if (blocked && !active.isEmpty()) conflictWaits.incrementAndGet();
                return;
            }
            if (WorldgenDispatcher.START_TURNS) turns++;
            var job = pending.remove(best);
            if (job.spatial() && job.order > serialBarrier) backfilled++;
            if (!overflow.isEmpty()) pending.add(overflow.removeFirst());
            active.add(job);
            depth = pending.size() + overflow.size();
            if (job.spatial()) spatial.incrementAndGet();
            else exclusive.incrementAndGet();
            concurrentPeak.accumulateAndGet(active.size(), Math::max);
            launches.add(job);
            if (!job.spatial()) return;
        }
    }

    private boolean available(Job job) {
        if (active.isEmpty()) return true;
        if (!job.spatial()) return false;
        for (var running : active) {
            if (!running.spatial() || job.group != 0 && job.group == running.group) return false;
            long reach = Math.max(job.write + running.read, running.write + job.read);
            if (Math.abs((long) job.x - running.x) <= reach && Math.abs((long) job.z - running.z) <= reach)
                return false;
        }
        return true;
    }

    private void dispatch(ArrayList<Job> launches) {
        for (var job : launches) {
            try {
                job.target.execute(() -> run(job));
            } catch (RejectedExecutionException stopped) {
                if (job.target != job.fallback) {
                    try {
                        job.fallback.execute(() -> run(job));
                    } catch (RejectedExecutionException fallbackStopped) {
                        reject(job, fallbackStopped);
                    }
                } else {
                    reject(job, stopped);
                }
            }
        }
    }

    private void run(Job job) {
        executingPeak.accumulateAndGet(executing.incrementAndGet(), Math::max);
        long started = System.nanoTime();
        try {
            job.task.run();
        } finally {
            busyNanos.addAndGet(System.nanoTime() - started);
            executing.decrementAndGet();
            finish(job);
        }
    }

    private void finish(Job job) {
        var launches = new ArrayList<Job>();
        boolean drainFallback;
        synchronized (this) {
            active.remove(job);
            if (fallbackMode) {
                while (!pending.isEmpty()) fallback.addLast(pending.remove(0));
                while (!overflow.isEmpty()) fallback.addLast(overflow.removeFirst());
            } else {
                prepare(launches);
            }
            depth = pending.size() + overflow.size();
            drainFallback = beginFallback();
        }
        dispatch(launches);
        if (drainFallback) drainFallback();
    }

    private void reject(Job job, RejectedExecutionException failure) {
        boolean drainFallback;
        synchronized (this) {
            active.remove(job);
            fallbackMode = true;
            claimedFallback.addLast(job);
            while (!pending.isEmpty()) fallback.addLast(pending.remove(0));
            while (!overflow.isEmpty()) fallback.addLast(overflow.removeFirst());
            depth = 0;
            LogUtils.getLogger().warn("ForgeScale draining accepted generation tasks locally after executor shutdown: {}",
                failure.getMessage());
            drainFallback = beginFallback();
        }
        if (drainFallback) drainFallback();
    }

    private boolean beginFallback() {
        if (!fallbackMode || !active.isEmpty() || fallbackRunning
                || fallback.isEmpty() && claimedFallback.isEmpty()) return false;
        fallbackRunning = true;
        return true;
    }

    private Job claimFallback() {
        int best = 0, urgent = -1, highest = 21;
        long rank = Long.MAX_VALUE;
        long serialBarrier = Long.MAX_VALUE;
        for (var job : fallback) if (!job.spatial()) serialBarrier = Math.min(serialBarrier, job.order);
        boolean reserved = WorldgenDispatcher.START_TURNS && (turns & 3) == 0;
        int index = 0;
        for (var job : fallback) {
            if (job.order > serialBarrier && job.spatial()) {
                index++;
                continue;
            }
            int boost = job.priority == null ? job.bonus : job.priority.rankBonus(job.bonus);
            if (reserved && boost > highest) {
                urgent = index;
                highest = boost;
            }
            if (job.order - boost < rank) {
                best = index;
                rank = job.order - boost;
            }
            index++;
        }
        if (urgent >= 0 && urgent != best) best = urgent;
        if (WorldgenDispatcher.START_TURNS) turns++;
        var iterator = fallback.iterator();
        for (int i = 0; i < best; i++) iterator.next();
        var job = iterator.next();
        iterator.remove();
        return job;
    }

    private void drainFallback() {
        while (true) {
            Job job;
            synchronized (this) {
                if (!active.isEmpty() || fallback.isEmpty() && claimedFallback.isEmpty()) {
                    fallbackRunning = false;
                    return;
                }
                job = claimedFallback.isEmpty() ? claimFallback() : claimedFallback.removeFirst();
                active.add(job);
                concurrentPeak.accumulateAndGet(1, Math::max);
            }
            try {
                job.task.run();
            } catch (RuntimeException | Error failure) {
                LogUtils.getLogger().error("ForgeScale generation task failed during shutdown", failure);
            } finally {
                synchronized (this) {
                    active.remove(job);
                }
            }
        }
    }
}
