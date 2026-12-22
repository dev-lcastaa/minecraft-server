package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import serverfixes.forgescale.ChunkPlanner.*;

final class ChunkPrefetch {
    static final boolean CORRIDOR = Boolean.getBoolean("forgescale.collisionReadiness");
    static final boolean ASYNC = Boolean.getBoolean("forgescale.asyncReadiness");
    static final boolean ADAPTIVE = ASYNC && CORRIDOR && Boolean.getBoolean("forgescale.adaptiveFlight");
    static final boolean ELASTIC = ASYNC && CORRIDOR && Boolean.getBoolean("forgescale.elasticTickets");
    static final boolean RESERVE = ADAPTIVE && GenerationLane.PRESSURE && Boolean.getBoolean("forgescale.flightReserve");
    static final int LIFETIME = 80;
    private static final TicketType<Long> TYPE = TicketType.m_9465_("forgescale_prefetch", Long::compare, LIFETIME);
    private final Map<UUID, Position> previous = new HashMap<>();
    private final Tickets tickets = new Tickets();
    private List<Target> ready = List.of();
    private List<Target> corridor = List.of();
    private List<Target> ahead = List.of();
    private long expires, plannedAt;
    private Scheduler.Ticket planning;
    private long tick;
    private int requested, throttled, immediate, admissions;
    private int extended, peakCapacity = 6;

    record Request(BooleanSupplier loaded, Runnable release, Supplier<CompletableFuture<Boolean>> start) {}

    static final class FlightBudget {
        static final int RESERVED_LEAD = 14;
        private double latency = 8;
        private int demand, recovery;
        private boolean congested;
        int limitedTicks;
        int capacity = 6;

        void pressure(int pending) {
            // Test T averaged ~9.5 ms per owner task. Stop feeding the queue
            // at about 150 ms of work and require sustained recovery.
            if (pending >= 16) congested = true;
            if (!congested) return;
            recovery = pending <= 6 ? recovery + 1 : 0;
            if (recovery >= 10) {
                recovery = 0;
                congested = false;
            } else {
                limitedTicks++;
                demand = 0;
                capacity = 6;
            }
        }

        int admissions(boolean reserve) {
            return congested && !reserve ? 1 : capacity > 6 ? 3 : 2;
        }

        int lead(boolean reserve) {
            return reserve ? Math.max(RESERVED_LEAD, horizon()) : horizon();
        }

        void sample(int ticks) {
            latency += (ticks - latency) / 8;
        }

        int horizon() {
            return Math.min(36, Math.max(8, (int) Math.ceil(latency) + ChunkPlanner.INTERVAL));
        }

        void adjust(int active, boolean gliding, boolean spare) {
            if (congested || !gliding || !spare || latency < 10 || active < capacity - 1) {
                demand = 0;
                capacity = Math.max(6, capacity - 1);
            } else if (active >= capacity && latency >= 14) {
                if (++demand == 3) {
                    capacity = Math.min(12, capacity + 1);
                    demand = 0;
                }
            } else demand = 0;
        }
    }

    static final class Tickets {
        final FlightBudget budget = new FlightBudget();
        private record Lease(long expires, Request request) {}
        private final Map<Key, Lease> active = new java.util.LinkedHashMap<>();
        private final HashSet<Key> completed = new HashSet<>();
        private final Map<Key, CompletableFuture<Boolean>> futures = new HashMap<>();
        int loaded, expired, hits, misses, readyTicks, started, recycled, unavailable, failed, reserved;

        void pump() {
            int budget = 2;
            var retry = new ArrayList<Key>();
            for (var entry : active.entrySet()) {
                var key = entry.getKey();
                if (completed.contains(key)) continue;
                var future = futures.get(key);
                if (future != null) {
                    if (!future.isDone() || future.isCompletedExceptionally() || future.getNow(false)) continue;
                    futures.remove(key);
                    unavailable++;
                    retry.add(key);
                    continue;
                }
                if (budget == 0) continue;
                var request = entry.getValue().request.start.get();
                futures.put(key, request);
                request.whenComplete((result, failure) -> {
                    if (failure != null) LogUtils.getLogger().error("ForgeScale FULL request failed for {}", key, failure);
                });
                started++;
                budget--;
            }
            for (var key : retry) {
                var lease = active.remove(key);
                active.put(key, lease);
            }
        }

        void recycle(Set<Key> needed, long tick) {
            active.entrySet().removeIf(entry -> {
                var key = entry.getKey();
                var lease = entry.getValue();
                if (!completed.contains(key) || needed.contains(key) || tick < lease.expires - LIFETIME + 10)
                    return false;
                completed.remove(key);
                var future = futures.remove(key);
                if (future != null && future.isCompletedExceptionally()) failed++;
                lease.request.release.run();
                recycled++;
                return true;
            });
        }

        int admit(List<Target> targets, long tick, Function<Target, Request> acquire) {
            return admit(targets, tick, 2, acquire);
        }

        int imminent(List<Target> targets, long tick, int limit, boolean reserve, Function<Target, Request> acquire) {
            return admit(targets, tick, limit, target -> {
                if (target.arrival() > (reserve ? FlightBudget.RESERVED_LEAD : 8)) return null;
                var lease = acquire.apply(target);
                if (lease != null && target.arrival() > 8) reserved++;
                return lease;
            });
        }

        int admit(List<Target> targets, long tick, int limit, Function<Target, Request> acquire) {
            int added = 0;
            for (Target target : targets) {
                if (added >= limit || active.size() >= budget.capacity) break;
                if (active.containsKey(target.key())) continue;
                Request request = acquire.apply(target);
                if (request == null) continue;
                active.put(target.key(), new Lease(tick + LIFETIME, request));
                added++;
            }
            return added;
        }

        void observe(Key key, boolean available) {
            if (!active.containsKey(key)) return;
            if (available) hits++;
            else misses++;
        }

        void publish(long tick) {
            if (!ChunkPriority.ENABLED) return;
            var ages = new HashMap<Key, Integer>();
            active.forEach((key, lease) -> {
                if (!completed.contains(key)) ages.put(key, (int) (tick + LIFETIME - lease.expires));
            });
            ChunkPriority.predict(ages);
        }

        void expire(long tick) {
            active.entrySet().removeIf(entry -> {
                Key key = entry.getKey();
                Lease lease = entry.getValue();
                if (tick != Long.MAX_VALUE && !completed.contains(key) && lease.request().loaded().getAsBoolean()) {
                    completed.add(key);
                    loaded++;
                    int elapsed = (int) (tick - (lease.expires() - LIFETIME));
                    readyTicks += elapsed;
                    budget.sample(elapsed);
                }
                if (tick < lease.expires()) return false;
                if (!completed.remove(key)) expired++;
                var future = futures.remove(key);
                if (future != null && future.isCompletedExceptionally()) failed++;
                lease.request().release().run();
                return true;
            });
        }
    }

    void observe(ServerLevel level, int x, int z, boolean available) {
        tickets.observe(new Key(level.m_46472_().m_135782_().toString(), x, z), available);
    }

    void beginTick(MinecraftServer server) {
        if (!ASYNC) return;
        if (GenerationLane.PRESSURE) tickets.budget.pressure(GenerationLane.backlog());
        if (tick % ChunkPlanner.INTERVAL == 0) admissions = tickets.budget.admissions(RESERVE);
        else if (tickets.budget.congested) admissions = Math.min(admissions, tickets.budget.admissions(RESERVE));
        tickets.pump();
        if (!CORRIDOR) return;
        var imminent = new ArrayList<Target>();
        for (var player : server.m_6846_().m_11314_()) {
            if (!player.m_21255_()) continue;
            var v = player.m_20184_();
            imminent.addAll(ADAPTIVE
                ? ChunkPlanner.imminent(position(player), v.f_82479_, v.f_82481_, tickets.budget.lead(RESERVE),
                    server.m_6846_().m_11312_())
                : ChunkPlanner.imminent(position(player), v.f_82479_, v.f_82481_));
        }
        imminent.sort(java.util.Comparator.comparingDouble(Target::arrival));
        if (ADAPTIVE) ahead = imminent;
        if (ChunkPriority.FLIGHT) prioritize(server, imminent, tick);
        int added = tickets.imminent(imminent, tick, admissions, RESERVE, target -> request(server, target));
        immediate += added;
        if (added > 0) tickets.publish(tick);
        requested += added;
        admissions -= added;
    }

    private void prioritize(MinecraftServer server, List<Target> imminent, long now) {
        var urgent = new HashMap<Key, Integer>();
        addMissing(server, urgent, imminent, 0);
        if (now < expires) addMissing(server, urgent, corridor, ChunkPriority.DEADLINES ? (int) (now - plannedAt) : 0);
        ChunkPriority.flight(urgent);
    }

    private static void addMissing(MinecraftServer server, Map<Key, Integer> urgent, List<Target> targets, int age) {
        for (Target target : targets) {
            int eta = (int) Math.ceil(target.arrival()) - age;
            if (urgent.size() == (ELASTIC ? 12 : 8) || eta > (ADAPTIVE ? 36 : 30)) break;
            if (missing(server, target) != null) urgent.merge(target.key(), eta, Math::min);
        }
    }

    void endTick(MinecraftServer server, Scheduler scheduler, boolean spareTime) {
        tick++;
        tickets.expire(tick);
        if (tickets.budget.congested) spareTime = false;
        if (spareTime && !ahead.isEmpty() && admissions > 0) {
            int added = tickets.admit(ahead, tick, admissions, target -> request(server, target));
            extended += added;
            requested += added;
            admissions -= added;
        }
        if (ELASTIC && tick % ChunkPlanner.INTERVAL == 0)
            tickets.budget.adjust(tickets.active.size(), server.m_6846_().m_11314_().stream()
                .anyMatch(ServerPlayer::m_21255_), spareTime);
        if (ChunkPriority.FLIGHT && CORRIDOR && !ASYNC) prioritize(server, List.of(), tick);
        if (!ready.isEmpty()) {
            if (ASYNC) {
                var needed = new HashSet<Key>();
                for (var target : ready) needed.add(target.key());
                tickets.recycle(needed, tick);
            }
            if (spareTime) {
                int added = tickets.admit(ready, tick, ASYNC ? admissions : 2, target -> request(server, target));
                if (ASYNC) admissions -= added;
                requested += added;
                ready = List.of();
            } else {
                throttled++;
                if (!ASYNC || tick - plannedAt >= ChunkPlanner.INTERVAL) ready = List.of();
            }
        }
        tickets.publish(tick);
        peakCapacity = Math.max(peakCapacity, tickets.budget.capacity);
        if (tick % ChunkPlanner.INTERVAL != 0) return;
        if (planning != null) {
            planning.cancel();
            planning = null;
        }
        var motions = new ArrayList<Motion>();
        var players = server.m_6846_();
        var current = new HashMap<UUID, Position>();
        for (ServerPlayer player : players.m_11314_()) {
            Position pos = position(player);
            current.put(pos.player(), pos);
            Position last = previous.get(pos.player());
            if (last != null && (last.x() != pos.x() || last.z() != pos.z()))
                motions.add(new Motion(last, pos));
        }
        previous.clear();
        previous.putAll(current);
        if (tick % 1200 == 0) {
            LogUtils.getLogger().info("ForgeScale prefetch 1200 ticks: requested={} active={} throttled={} "
                    + "ready={} readyTicksTotal={} expiredUnready={} rayHits={} rayMisses={} "
                    + "futureRequests={} unavailable={} recycled={} immediate={} failed={} horizon={} capacity={} peakCapacity={} ahead={} limitedTicks={} reserved={}",
                requested, tickets.active.size(), throttled, tickets.loaded, tickets.readyTicks,
                tickets.expired, tickets.hits, tickets.misses, tickets.started, tickets.unavailable, tickets.recycled, immediate, tickets.failed,
                ADAPTIVE ? tickets.budget.lead(RESERVE) : 8, tickets.budget.capacity, peakCapacity, extended,
                tickets.budget.limitedTicks, tickets.reserved);
            tickets.reserved = 0;
            tickets.budget.limitedTicks = 0;
            peakCapacity = tickets.budget.capacity;
            extended = 0;
            immediate = tickets.failed = 0;
            tickets.started = tickets.unavailable = tickets.recycled = 0;
            requested = throttled = 0;
            tickets.loaded = tickets.readyTicks = tickets.expired = tickets.hits = tickets.misses = 0;
        }
        if (motions.isEmpty()) return;
        if (!spareTime && !(ChunkPriority.FLIGHT && CORRIDOR)) {
            throttled++;
            return;
        }
        long sampled = tick;
        var priority = motions.stream().anyMatch(m -> m.to().gliding())
            ? Scheduler.Priority.URGENT : Scheduler.Priority.NORMAL;
        try {
            planning = scheduler.submit(priority, new ChunkPlanner(motions, players.m_11312_(), CORRIDOR),
                () -> tick - sampled < ChunkPlanner.INTERVAL, plan -> {
                    ready = plan;
                    plannedAt = sampled;
                    if (ChunkPriority.FLIGHT && CORRIDOR) {
                        corridor = plan;
                        expires = sampled + ChunkPlanner.INTERVAL + 1;
                    }
                });
        } catch (RejectedExecutionException full) {
            throttled++;
        }
    }

    private static Position position(ServerPlayer player) {
        return new Position(player.m_20148_(), player.m_284548_().m_46472_().m_135782_().toString(),
            player.m_20185_(), player.m_20189_(), player.m_21255_());
    }

    private static ServerLevel missing(MinecraftServer server, Target target) {
        Key key = target.key();
        ServerPlayer player = server.m_6846_().m_11259_(target.origin().player());
        if (player == null || !target.valid(position(player))) return null;
        ServerLevel level = player.m_284548_();
        var pos = new ChunkPos(key.x(), key.z());
        if (!level.m_6857_().m_61927_(pos)) return null;
        var chunks = level.m_7726_();
        if (chunks.m_7131_(key.x(), key.z()) != null) return null;
        return level;
    }

    private static Request request(MinecraftServer server, Target target) {
        var level = missing(server, target);
        if (level == null) return null;
        var key = target.key();
        var pos = new ChunkPos(key.x(), key.z());
        var chunks = level.m_7726_();
        chunks.m_8387_(TYPE, pos, 0, pos.m_45588_());
        return new Request(() -> chunks.m_7131_(key.x(), key.z()) != null,
            () -> chunks.m_8438_(TYPE, pos, 0, pos.m_45588_()),
            () -> ((ChunkReadiness) chunks).forgescale$requestFull(key.x(), key.z())
                .thenApply(result -> result.left().isPresent()));
    }

    void close() {
        if (planning != null) planning.cancel();
        tickets.expire(Long.MAX_VALUE);
    }
}
