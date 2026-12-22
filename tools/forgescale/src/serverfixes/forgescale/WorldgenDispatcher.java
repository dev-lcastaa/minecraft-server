package serverfixes.forgescale;

import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

public final class WorldgenDispatcher {
    static final boolean EXPANDED = Boolean.getBoolean("forgescale.expandedDispatch");
    static final boolean COLLISION_TURNS = ChunkPriority.DEADLINES && Boolean.getBoolean("forgescale.collisionTurns");
    static final boolean START_TURNS = EXPANDED && ChunkPriority.DEADLINES && ChunkPriority.FLIGHT
        && Boolean.getBoolean("forgescale.startTurns");
    private static final AtomicInteger bypasses = new AtomicInteger();
    private final AtomicInteger startBypasses = new AtomicInteger();
    private final AtomicInteger peakStarts = new AtomicInteger();
    private static volatile WorldgenDispatcher current;
    private final WeakHashMap<ServerLevel, Turns> starts = new WeakHashMap<>();
    private final AtomicInteger ordered = new AtomicInteger();
    private final AtomicInteger references = new AtomicInteger();
    private final AtomicInteger lighting = new AtomicInteger();
    private final AtomicInteger publication = new AtomicInteger();
    private final AtomicInteger loaded = new AtomicInteger();
    private final AtomicInteger directLoads = new AtomicInteger();
    private final AtomicInteger readyLoads = new AtomicInteger();
    private final ChunkWorkers workers;
    private final AtomicInteger serial = new AtomicInteger();
    private final AtomicInteger fallback = new AtomicInteger();
    private final AtomicInteger biomes = new AtomicInteger();
    private final AtomicInteger noise = new AtomicInteger();
    private final AtomicInteger surface = new AtomicInteger();

    WorldgenDispatcher(ChunkWorkers workers) {
        this.workers = workers;
    }

    static ChunkWorkers start() {
        if (Boolean.getBoolean("forgescale.worldgenDispatcher"))
            current = new WorldgenDispatcher(new ChunkWorkers(2, 64, "worldgen"));
        LogUtils.getLogger().info("ForgeScale worldgen dispatcher workers={} expanded={} startTurns={}",
            current == null ? 0 : 2, EXPANDED, START_TURNS);
        return current == null ? null : current.workers;
    }

    static void stop() {
        var active = current;
        current = null;
        if (active != null) active.workers.close();
    }

    static void report() {
        var active = current;
        if (active != null) LogUtils.getLogger().info(
            "ForgeScale worldgen dispatched: biomes={} noise={} surface={} serial={} fallback={} "
                + "references={} lighting={} publicationHandoffs={} orderedStarts={} collisionBypasses={} "
                + "startBypasses={} peakPendingStarts={} parallelLoads={} directLoads={} readyLoads={}",
            active.biomes.getAndSet(0), active.noise.getAndSet(0), active.surface.getAndSet(0),
            active.serial.getAndSet(0), active.fallback.getAndSet(0), active.references.getAndSet(0),
            active.lighting.getAndSet(0), active.publication.getAndSet(0), active.ordered.getAndSet(0),
            bypasses.getAndSet(0), active.startBypasses.getAndSet(0), active.peakStarts.getAndSet(0),
            active.loaded.getAndSet(0), active.directLoads.getAndSet(0), active.readyLoads.getAndSet(0));
    }

    public static Executor select(Executor mailbox, CompletableFuture<Either<List<ChunkAccess>,
            ChunkHolder.ChunkLoadingFailure>> dependencies, ChunkHolder holder, ChunkStatus status,
            ChunkGenerator generator, ServerLevel level) {
        var active = current;
        if (active == null) return mailbox;
        boolean urgent = holder.m_140093_() <= ChunkLevel.m_287141_(ChunkStatus.f_62326_);
        if (EXPANDED && status == ChunkStatus.f_62315_ && generator instanceof NoiseBasedChunkGenerator) {
            Turns queue = GenerationLane.ENABLED ? null : active.legacyStarts(level);
            return task -> {
                var result = dependencies.getNow(null);
                var chunks = result == null ? null : result.left().orElse(null);
                if (chunks != null && !chunks.isEmpty() && eligible(chunks, status.m_62482_())) {
                    var priority = ChunkPriority.FLIGHT && mailbox instanceof ChunkWorkers.Source source
                        ? source.priority() : null;
                    Runnable work = ColumnNoise.START ? () -> ColumnNoise.runStart(task) : task;
                    Runnable start = StructureHeights.DENSITY ? () -> StructureHeights.runStart(work) : work;
                    if (queue == null) {
                        mailbox.execute(start);
                        active.ordered.incrementAndGet();
                        return;
                    }
                    if (queue.submit(mailbox, start, priority == null ? bonus(mailbox, urgent) : urgent ? 8 : 0, priority)) {
                        active.ordered.incrementAndGet();
                        return;
                    }
                }
                active.serial.incrementAndGet();
                mailbox.execute(task);
            };
        }
        AtomicInteger counter = status == ChunkStatus.f_62317_ ? active.biomes
            : status == ChunkStatus.f_62318_ ? active.noise
            : status == ChunkStatus.f_62319_ ? active.surface
            : !EXPANDED ? null
            : status == ChunkStatus.f_62316_ ? active.references
            : status == ChunkStatus.f_279614_ || status == ChunkStatus.f_62323_ ? active.lighting
            : status == ChunkStatus.f_62326_ ? active.publication : null;
        boolean passthrough = passThrough(status);
        if ((counter == null && !passthrough) || !(generator instanceof NoiseBasedChunkGenerator)) {
            active.serial.incrementAndGet();
            return mailbox;
        }
        return active.ready(mailbox, dependencies, status.m_62482_(), urgent, counter,
            passthrough ? status : null, level, holder, status);
    }

    private static boolean passThrough(ChunkStatus status) {
        return GenerationLane.ENABLED && (status == ChunkStatus.f_62317_
            || status == ChunkStatus.f_62318_ || status == ChunkStatus.f_62319_
            || EXPANDED && (status == ChunkStatus.f_62316_ || status == ChunkStatus.f_62320_
                || status == ChunkStatus.f_62322_ || status == ChunkStatus.f_62324_));
    }

    // ChunkMap can finish an already-generated status before building a dependency future.
    public static void directLoad(ChunkStatus status) {
        var active = current;
        if (active != null && passThrough(status)) active.directLoads.incrementAndGet();
    }

    private Turns legacyStarts(ServerLevel level) {
        synchronized (starts) {
            return starts.computeIfAbsent(level, ignored -> startQueue());
        }
    }

    Turns startQueue() {
        return new Turns(START_TURNS, startBypasses, peakStarts);
    }

    // A separate queue per executor: a turn can only claim work belonging to that same owner.
    static final class Turns {
        private record Start(long order, int bonus, ChunkPriority priority, Runnable task) {}
        private final ArrayList<Start> pending = new ArrayList<>();
        private final ArrayDeque<Start> overflow = new ArrayDeque<>();
        private long sequence;
        private final boolean reserve;
        private final AtomicInteger promotions, peak;
        private int turns;

        Turns() {
            this(false);
        }

        Turns(boolean reserve) {
            this(reserve, bypasses, null);
        }

        Turns(boolean reserve, AtomicInteger promotions, AtomicInteger peak) {
            this.reserve = reserve;
            this.promotions = promotions;
            this.peak = peak;
        }

        boolean submit(Executor owner, Runnable task, int bonus) {
            return submit(owner, task, bonus, null);
        }

        synchronized boolean submit(Executor owner, Runnable task, int bonus, ChunkPriority priority) {
            if (pending.size() >= 128) return false;
            long order = sequence++;
            var entry = new Start(order, bonus, priority, task);
            pending.add(entry);
            if (peak != null) peak.accumulateAndGet(pending.size(), Math::max);
            try {
                owner.execute(this::runNext);
            } catch (RuntimeException | Error failure) {
                pending.remove(entry);
                throw failure;
            }
            return true;
        }

        // Mandatory continuations must never spill onto a second, conflicting owner.
        void enqueue(Runnable task, int bonus, ChunkPriority priority) {
            var entry = new Start(sequence++, bonus, priority, task);
            if (pending.size() < 512) pending.add(entry);
            else overflow.addLast(entry);
        }

        int size() {
            return pending.size() + overflow.size();
        }

        private void runNext() {
            Runnable next;
            synchronized (this) {
                next = claim();
            }
            next.run();
        }

        Runnable claim() {
            return claim(false);
        }

        Runnable claim(boolean flightReserve) {
            int best = 0;
            long rank = Long.MAX_VALUE;
            // One in four turns can reach past the age cutoff. Never idle a worker.
            boolean reserved = reserve && (turns++ & 3) == 0;
            // Flight priority buckets cover two ticks each. Include ETA 14-15 on the level lane.
            int urgent = -1, highest = flightReserve ? 19 : 21;
            for (int i = 0; i < pending.size(); i++) {
                var entry = pending.get(i);
                if (!reserved && entry.order - 32 >= rank) break;
                int boost = entry.priority == null ? entry.bonus : entry.priority.rankBonus(entry.bonus);
                if (reserved && boost > highest) {
                    urgent = i;
                    highest = boost;
                }
                if (entry.order - boost < rank) {
                    best = i;
                    rank = entry.order - boost;
                }
            }
            if (urgent >= 0 && urgent != best) {
                best = urgent;
                rank = pending.get(best).order - highest;
                promotions.incrementAndGet();
            }
            var next = pending.remove(best);
            if (!overflow.isEmpty()) pending.add(overflow.removeFirst());
            if (next.priority != null) ChunkPriority.recordPromotion((int) (next.order - rank));
            return next.task;
        }
    }

    Executor ready(Executor mailbox, CompletableFuture<Either<List<ChunkAccess>,
            ChunkHolder.ChunkLoadingFailure>> dependencies, ChunkStatus parent, boolean urgent, AtomicInteger counter) {
        return ready(mailbox, dependencies, parent, urgent, counter, null, null, null, null);
    }

    private Executor ready(Executor mailbox, CompletableFuture<Either<List<ChunkAccess>,
            ChunkHolder.ChunkLoadingFailure>> dependencies, ChunkStatus parent, boolean urgent,
            AtomicInteger counter, ChunkStatus passthrough, ServerLevel level,
            ChunkHolder holder, ChunkStatus status) {
        // thenComposeAsync only submits after normal dependency completion. Never wait on a pool thread.
        return task -> {
            var result = dependencies.getNow(null);
            var chunks = result == null ? null : result.left().orElse(null);
            boolean load = passthrough != null && chunks != null && !chunks.isEmpty()
                && chunks.get(chunks.size() / 2).m_6415_().m_62427_(passthrough);
            if (load) readyLoads.incrementAndGet();
            if (!load && (counter == null || chunks == null || chunks.isEmpty() || !eligible(chunks, parent))) {
                serial.incrementAndGet();
            } else {
                int bonus = (urgent ? 8 : 0) + (load ? 1 : 0);
                var priority = mailbox instanceof ChunkWorkers.Source source ? source.priority() : null;
                if (GenerationLane.REGIONS && level != null && holder != null) {
                    Executor work = job -> {
                        if (workers.submit(job, bonus, priority)) (load ? loaded : counter).incrementAndGet();
                        else {
                            fallback.incrementAndGet();
                            GenerationLane.background().execute(job);
                        }
                    };
                    GenerationLane.routeTo(work, GenerationLane.background(), level, holder, status).execute(task);
                    return;
                }
                if (workers.submit(task, bonus, priority)) {
                    (load ? loaded : counter).incrementAndGet();
                    return;
                }
                fallback.incrementAndGet();
            }

            mailbox.execute(task);
        };
    }

    private static int bonus(Executor mailbox, boolean urgent) {
        int normal = urgent ? 8 : 0;
        return mailbox instanceof ChunkWorkers.Source source && source.priority() != null
            ? source.priority().bonus(normal) : normal;
    }

    private static boolean eligible(List<ChunkAccess> chunks, ChunkStatus parent) {
        var center = chunks.get(chunks.size() / 2);
        if (center.getClass() != ProtoChunk.class || center.m_6415_() != parent) return false;
        for (var chunk : chunks) {
            if (chunk.m_187675_() || chunk.m_183376_() != null) return false;
        }
        return true;
    }
}
