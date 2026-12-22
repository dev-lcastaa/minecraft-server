package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.living.LivingEvent;

// Advisory broad phase. No entity references or level objects cross the scheduler boundary.
final class RegionQueries {
    static final boolean INDEX = Boolean.getBoolean("forgescale.regionIndex");
    private final Map<Region, List<Point>> index = new HashMap<>();
    private int queries, hits, stale;
    private final Thread owner = Thread.currentThread();
    private final ArrayList<Mob> mobs = new ArrayList<>();
    private final ArrayList<Scheduler.Ticket> pending = new ArrayList<>();
    private int tick, sampled, submitted, delivered, comparisons, nearby, rejected;

    record Point(String dimension, double x, double y, double z, UUID id) {}
    record Region(String dimension, int x, int z) {}
    record Counts(int comparisons, int nearby, Map<Region, List<Point>> index) {}

    record Search(List<Point> points, int shard) implements Scheduler.Snapshot<Counts> {
        Search { points = List.copyOf(points); }

        @Override public Counts compute() {
            var buckets = new HashMap<Region, List<Point>>();
            int checks = 0, pairs = 0;
            for (var point : points) {
                int x = (int) Math.floor(point.x / 16), z = (int) Math.floor(point.z / 16);
                // The later point owns each pair. Both shards see every earlier neighbor across borders.
                if (((x + z) & 1) == shard) {
                    for (int i = x - 1; i <= x + 1; i++) for (int j = z - 1; j <= z + 1; j++) {
                        var neighbors = buckets.get(new Region(point.dimension, i, j));
                        if (neighbors == null) continue;
                        for (var other : neighbors) {
                            checks++;
                            double dx = point.x - other.x, dy = point.y - other.y, dz = point.z - other.z;
                            if (dx * dx + dy * dy + dz * dz <= 256) pairs++;
                        }
                    }
                }
                buckets.computeIfAbsent(new Region(point.dimension, x, z), ignored -> new ArrayList<>()).add(point);
            }
            if (!INDEX) return new Counts(checks, pairs, Map.of());
            buckets.keySet().removeIf(key -> ((key.x + key.z) & 1) != shard);
            buckets.replaceAll((key, values) -> List.copyOf(values));
            return new Counts(checks, pairs, Map.copyOf(buckets));
        }
    }

    // A positive result can promote a probe, never authorize movement or exclude vanilla candidates.
    boolean nearby(ServerLevel level, Mob subject) {
        if (!INDEX || index.isEmpty()) return false;
        queries++;
        String dimension = level.m_46472_().m_135782_().toString();
        int x = (int) Math.floor(subject.m_20185_() / 16), z = (int) Math.floor(subject.m_20189_() / 16);
        for (int i = x - 1; i <= x + 1; i++) for (int j = z - 1; j <= z + 1; j++) {
            var candidates = index.get(new Region(dimension, i, j));
            if (candidates == null) continue;
            for (var point : candidates) {
                if (point.id.equals(subject.m_20148_())) continue;
                if (!(level.m_8791_(point.id) instanceof Mob other) || other.m_213877_() || other.m_9236_() != level) {
                    stale++;
                    continue;
                }
                double dx = other.m_20185_() - subject.m_20185_(), dy = other.m_20186_() - subject.m_20186_();
                double dz = other.m_20189_() - subject.m_20189_();
                if (dx * dx + dy * dy + dz * dz <= 256) {
                    hits++;
                    return true;
                }
            }
        }
        return false;
    }

    void capture(LivingEvent.LivingTickEvent event) {
        if (Thread.currentThread() == owner && tick % 10 == 0 && mobs.size() < 128
                && event.getEntity() instanceof Mob mob && mob.m_9236_() instanceof ServerLevel) mobs.add(mob);
    }

    void flush(Scheduler scheduler) {
        if (tick % 10 == 0) index.clear();
        if (mobs.isEmpty()) return;
        var points = new ArrayList<Point>(mobs.size());
        for (var mob : mobs) {
            if (mob.m_213877_() || !(mob.m_9236_() instanceof ServerLevel level)) continue;
            double x = mob.m_20185_(), y = mob.m_20186_(), z = mob.m_20189_();
            if (Math.abs(x) <= 30_000_000 && Double.isFinite(y) && Math.abs(z) <= 30_000_000)
                points.add(new Point(level.m_46472_().m_135782_().toString(), x, y, z, mob.m_20148_()));
        }
        mobs.clear();
        if (points.size() < 2) return;
        var snapshot = List.copyOf(points);
        sampled += snapshot.size();
        for (int shard = 0; shard < 2; shard++) {
            try {
                pending.add(scheduler.submit(Scheduler.Priority.BACKGROUND, new Search(snapshot, shard),
                    () -> true, result -> {
                        delivered++;
                        comparisons += result.comparisons;
                        nearby += result.nearby;
                        index.putAll(result.index);
                    }));
                submitted++;
            } catch (RejectedExecutionException full) {
                rejected++;
            }
        }
    }

    void cancel() {
        for (var ticket : pending) ticket.cancel();
        pending.clear();
        mobs.clear();
    }

    void advance() {
        cancel();
        if (++tick % 1200 == 0) {
            LogUtils.getLogger().info("ForgeScale region queries: sampled={} submitted={} delivered={} "
                + "comparisons={} nearby={} rejected={} indexQueries={} validatedHits={} staleCandidates={}",
                sampled, submitted, delivered, comparisons, nearby, rejected, queries, hits, stale);
            queries = hits = stale = 0;
            sampled = submitted = delivered = comparisons = nearby = rejected = 0;
        }
    }
}
