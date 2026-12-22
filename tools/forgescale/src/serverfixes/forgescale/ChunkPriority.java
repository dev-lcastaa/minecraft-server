package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;
import serverfixes.forgescale.ChunkPlanner.Key;

public final class ChunkPriority {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.urgentDependencies");
    static final boolean FLIGHT = ENABLED && Boolean.getBoolean("forgescale.flightPriority");
    private static volatile Set<Key> flight = Set.of();
    private static final LongAdder flightPromotions = new LongAdder();
    private static final LongAdder promoted = new LongAdder();
    private static volatile Set<Key> predicted = Set.of();
    private static volatile Set<Key> entities = Set.of();
    private static final LongAdder entityPromotions = new LongAdder();
    private static volatile Wait waiting;

    private record Wait(Key key, CompletableFuture<?> future, Wait previous) {}

    static void predict(Set<Key> keys) {
        if (ENABLED) predicted = Set.copyOf(keys);
    }

    static void flight(Set<Key> keys) {
        flight = Set.copyOf(keys);
    }

    static void entities(Set<Key> keys) {
        entities = keys;
    }

    public static void await(ServerChunkCache cache, int x, int z, CompletableFuture<?> future) {
        if (!ENABLED || future.isDone()) return;
        await(new Key(cache.f_8329_.m_46472_().m_135782_().toString(), x, z), future);
    }

    static void await(Key key, CompletableFuture<?> future) {
        waiting = new Wait(key, future, waiting);
    }

    static void resume() {
        var head = waiting;
        while (head != null && head.future.isDone()) head = head.previous;
        waiting = head;
    }

    static void reset() {
        waiting = null;
        predicted = Set.of();
        flight = Set.of();
        flightPromotions.reset();
        entities = Set.of();
        entityPromotions.reset();
        promoted.reset();
    }

    static void report() {
        if (ENABLED) LogUtils.getLogger().info("ForgeScale dependency promotions={} entityPromotions={} flightPromotions={}",
            promoted.sumThenReset(), entityPromotions.sumThenReset(), flightPromotions.sumThenReset());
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

    private boolean covers(Key key) {
        return center.dimension().equals(key.dimension()) && Math.abs(center.x() - key.x()) <= radius
            && Math.abs(center.z() - key.z()) <= radius;
    }

    int rankBonus(int normal) {
        for (var w = waiting; w != null; w = w.previous) {
            if (!w.future.isDone() && covers(w.key)) return 14;
        }
        for (var key : flight) if (covers(key)) return 13;
        for (var key : predicted) {
            if (covers(key)) return 11;
        }
        return normal < 6 && entities.contains(center) ? 6 : normal;
    }

    int bonus(int normal) {
        int result = rankBonus(normal);
        recordPromotion(result);
        return result;
    }

    static void recordPromotion(int result) {
        if (result >= 11) promoted.increment();
        if (result == 13) flightPromotions.increment();
        if (result == 6) entityPromotions.increment();
    }
}
