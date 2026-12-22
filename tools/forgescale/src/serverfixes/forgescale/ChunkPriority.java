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
    private static final LongAdder promoted = new LongAdder();
    private static volatile Set<Key> predicted = Set.of();
    private static volatile Set<Key> entities = Set.of();
    private static final LongAdder entityPromotions = new LongAdder();
    private static volatile Wait waiting;

    private record Wait(Key key, CompletableFuture<?> future, Wait previous) {}

    static void predict(Set<Key> keys) {
        if (ENABLED) predicted = Set.copyOf(keys);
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
        entities = Set.of();
        entityPromotions.reset();
        promoted.reset();
    }

    static void report() {
        if (ENABLED) LogUtils.getLogger().info("ForgeScale dependency promotions={} entityPromotions={}",
            promoted.sumThenReset(), entityPromotions.sumThenReset());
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

    int bonus(int normal) {
        for (var w = waiting; w != null; w = w.previous) {
            if (!w.future.isDone() && covers(w.key)) {
                promoted.increment();
                return 14;
            }
        }
        for (var key : predicted) {
            if (covers(key)) {
                promoted.increment();
                return 11;
            }
        }
        if (normal < 6 && entities.contains(center)) {
            entityPromotions.increment();
            return 6;
        }
        return normal;
    }
}
