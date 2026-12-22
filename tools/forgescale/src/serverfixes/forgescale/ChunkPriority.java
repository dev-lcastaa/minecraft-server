package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;
import serverfixes.forgescale.ChunkPlanner.Key;

public final class ChunkPriority {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.urgentDependencies");
    static final boolean FLIGHT = ENABLED && Boolean.getBoolean("forgescale.flightPriority");
    static final boolean DEADLINES = ENABLED && Boolean.getBoolean("forgescale.deadlines");
    private static volatile Map<Key, Integer> flight = Map.of();
    private static final LongAdder waits = new LongAdder(), anticipated = new LongAdder(), neighbors = new LongAdder();
    private static final LongAdder flightPromotions = new LongAdder();
    private static final LongAdder promoted = new LongAdder();
    private static volatile Map<Key, Integer> predicted = Map.of();
    private static volatile Set<Key> entities = Set.of();
    private static final LongAdder entityPromotions = new LongAdder();
    private static volatile Wait waiting;

    private record Wait(Key key, CompletableFuture<?> future, Wait previous, Integer eta, Integer ticketAge) {}

    static void predict(Map<Key, Integer> ages) {
        if (ENABLED) predicted = Map.copyOf(ages);
    }

    static void flight(Map<Key, Integer> keys) {
        flight = Map.copyOf(keys);
    }

    static void entities(Set<Key> keys) {
        entities = keys;
    }

    public static void await(ServerChunkCache cache, int x, int z, CompletableFuture<?> future) {
        if (!ENABLED || future.isDone()) return;
        await(new Key(cache.f_8329_.m_46472_().m_135782_().toString(), x, z), future);
    }

    static void await(Key key, CompletableFuture<?> future) {
        waits.increment();
        Integer age = predicted.get(key);
        if (flight.containsKey(key) || age != null) anticipated.increment();
        waiting = new Wait(key, future, waiting, flight.get(key), age);
    }

    static String forecast() {
        var head = waiting;
        if (head == null) return "none";
        return (head.eta == null ? "outside" : "eta:" + head.eta)
            + (head.ticketAge == null ? "" : "+ticket ticketAgeTicks=" + head.ticketAge);
    }

    static void resume() {
        var head = waiting;
        while (head != null && head.future.isDone()) head = head.previous;
        waiting = head;
    }

    static void reset() {
        waiting = null;
        predicted = Map.of();
        flight = Map.of();
        waits.reset();
        anticipated.reset();
        neighbors.reset();
        flightPromotions.reset();
        entities = Set.of();
        entityPromotions.reset();
        promoted.reset();
    }

    static void report() {
        if (ENABLED) LogUtils.getLogger().info("ForgeScale dependency promotions={} entityPromotions={} flightPromotions={} "
            + "neighborPromotions={} incompleteWaits={} anticipatedWaits={}", promoted.sumThenReset(),
            entityPromotions.sumThenReset(), flightPromotions.sumThenReset(), neighbors.sumThenReset(),
            waits.sumThenReset(), anticipated.sumThenReset());
    }

    static ChunkPriority forStage(ServerLevel level, int x, int z, ChunkStatus status) {
        return new ChunkPriority(new Key(level.m_46472_().m_135782_().toString(), x, z),
            ChunkStatus.m_62370_(status));
    }

    private final Key center;
    private final int radius;

    ChunkPriority(Key center, int radius) {
        this.center = center;
        this.radius = radius;
    }

    private int distance(Key key) {
        return center.dimension().equals(key.dimension())
            ? Math.max(Math.abs(center.x() - key.x()), Math.abs(center.z() - key.z())) : Integer.MAX_VALUE;
    }

    int rankBonus(int normal) {
        int boost = normal;
        for (var w = waiting; w != null; w = w.previous) {
            if (w.future.isDone()) continue;
            int d = distance(w.key);
            if (d <= radius) return DEADLINES ? 30 : 14;
            if (DEADLINES && d == radius + 1) boost = Math.max(boost, 10);
        }
        for (var entry : flight.entrySet()) {
            int d = distance(entry.getKey());
            if (d <= radius) {
                if (!DEADLINES) return 13;
                boost = Math.max(boost, 27 - Math.min(15, Math.max(0, entry.getValue()) / 2));
            } else if (DEADLINES && d == radius + 1 && entry.getValue() <= 10) {
                // Neighbor updates, including fluid checks, can reach one chunk beyond the swept path.
                boost = Math.max(boost, 10);
            }
        }
        if (boost > 11) return boost;
        for (var key : predicted.keySet()) {
            if (distance(key) <= radius) return 11;
        }
        return boost < 6 && entities.contains(center) ? 6 : boost;
    }

    int bonus(int normal) {
        int result = rankBonus(normal);
        recordPromotion(result);
        return result;
    }

    static void recordPromotion(int result) {
        if (result >= 11) promoted.increment();
        if (result == 10) neighbors.increment();
        if (DEADLINES ? result >= 12 && result <= 27 : result == 13) flightPromotions.increment();
        if (result == 6) entityPromotions.increment();
    }
}
