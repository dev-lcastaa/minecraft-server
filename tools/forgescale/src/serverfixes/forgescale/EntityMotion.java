package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.living.LivingEvent;
import serverfixes.forgescale.ChunkPlanner.Key;

final class EntityMotion {
    private static final int LIMIT = 128;
    private final Thread owner = Thread.currentThread();
    private final ArrayList<Body> bodies = new ArrayList<>();
    private final HashSet<Key> hints = new HashSet<>();
    private final ArrayList<Scheduler.Ticket> pending = new ArrayList<>();
    private ServerLevel currentLevel;
    private int tick, sampledThisTick, sampled, jobs, delivered, stale, rejected, crossings;

    record Body(UUID id, double x, double z, double dx, double dz, double radius) {
        boolean valid(double nowX, double nowZ, double vx, double vz) {
            return Math.abs(nowX - x) <= 4 && Math.abs(nowZ - z) <= 4 && dx * vx + dz * vz > 0;
        }
    }
    record Crossing(Body body, int x, int z) {}

    record Batch(List<Body> bodies) implements Scheduler.Snapshot<List<Crossing>> {
        Batch {
            bodies = List.copyOf(bodies);
        }

        @Override public List<Crossing> compute() {
            var result = new ArrayList<Crossing>();
            for (var b : bodies) {
                // Project the horizontal collision envelope for eight ticks, at most one chunk ahead.
                double scale = Math.min(8, 16 / Math.hypot(b.dx, b.dz));
                double x = b.x + b.dx * scale, z = b.z + b.dz * scale;
                for (int cx = chunk(Math.min(b.x, x) - b.radius); cx <= chunk(Math.max(b.x, x) + b.radius); cx++) {
                    for (int cz = chunk(Math.min(b.z, z) - b.radius); cz <= chunk(Math.max(b.z, z) + b.radius); cz++) {
                        if (cx != chunk(b.x) || cz != chunk(b.z)) result.add(new Crossing(b, cx, cz));
                    }
                }
            }
            return List.copyOf(result);
        }

        private static int chunk(double coordinate) {
            return (int) Math.floor(coordinate / 16);
        }
    }

    void capture(LivingEvent.LivingTickEvent event, Scheduler scheduler) {
        if (Thread.currentThread() != owner || !(event.getEntity() instanceof Mob mob)
                || !(mob.m_9236_() instanceof ServerLevel level) || (mob.m_19879_() & 3) != (tick & 3)) return;
        var v = mob.m_20184_();
        if (!(v.f_82479_ * v.f_82479_ + v.f_82481_ * v.f_82481_ >= 0.0025)
                || !Double.isFinite(v.f_82479_) || !Double.isFinite(v.f_82481_)) return;
        if (sampledThisTick >= LIMIT) return;
        var box = mob.m_20191_();
        double radius = Math.max(box.f_82291_ - box.f_82288_, box.f_82293_ - box.f_82290_) / 2 + 1;
        if (!(radius <= 8 && radius >= 1 && Math.abs(mob.m_20185_()) <= 30_000_000
                && Math.abs(mob.m_20189_()) <= 30_000_000)) return;
        if (level != currentLevel) flush(scheduler);
        currentLevel = level;
        bodies.add(new Body(mob.m_20148_(), mob.m_20185_(), mob.m_20189_(), v.f_82479_, v.f_82481_, radius));
        sampled++;
        sampledThisTick++;
        if (bodies.size() == 32) flush(scheduler);
    }

    void flush(Scheduler scheduler) {
        if (bodies.isEmpty()) return;
        var level = currentLevel;
        int generation = tick;
        int size = bodies.size();
        int batchSize = size > 1 && pending.isEmpty() ? (size + 1) / 2 : size;
        for (int i = 0; i < size; i += batchSize) {
            if (pending.size() >= 6) {
                rejected++;
                break;
            }
            var batch = new Batch(bodies.subList(i, Math.min(size, i + batchSize)));
            try {
                pending.add(scheduler.submit(Scheduler.Priority.BACKGROUND, batch,
                    () -> tick == generation && level.m_7654_().m_129880_(level.m_46472_()) == level,
                    result -> apply(level, result)));
                jobs++;
            } catch (RejectedExecutionException full) {
                rejected++;
            }
        }
        bodies.clear();
        currentLevel = null;
    }

    private void apply(ServerLevel level, List<Crossing> result) {
        delivered++;
        for (var c : result) {
            if (hints.size() >= 16) break;
            var entity = level.m_8791_(c.body.id);
            if (!(entity instanceof Mob mob) || mob.m_213877_() || mob.m_9236_() != level) {
                stale++;
                continue;
            }
            var v = mob.m_20184_();
            if (!c.body.valid(mob.m_20185_(), mob.m_20189_(), v.f_82479_, v.f_82481_)) {
                stale++;
                continue;
            }
            crossings++;
            if (level.m_7726_().m_7131_(c.x, c.z) == null)
                hints.add(new Key(level.m_46472_().m_135782_().toString(), c.x, c.z));
        }
    }

    void cancel() {
        for (var ticket : pending) ticket.cancel();
        pending.clear();
    }

    void advance() {
        cancel();
        ChunkPriority.entities(Set.copyOf(hints));
        hints.clear();
        sampledThisTick = 0;
        if (++tick % 1200 == 0) {
            LogUtils.getLogger().info("ForgeScale entity motion: sampled={} batches={} delivered={} crossings={} stale={} rejected={}",
                sampled, jobs, delivered, crossings, stale, rejected);
            sampled = jobs = delivered = crossings = stale = rejected = 0;
        }
    }
}
