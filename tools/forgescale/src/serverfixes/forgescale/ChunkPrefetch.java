package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import serverfixes.forgescale.ChunkPlanner.*;

final class ChunkPrefetch {
    static final int LIFETIME = 80;
    private static final TicketType<Long> TYPE = TicketType.m_9465_("forgescale_prefetch", Long::compare, LIFETIME);
    private final Map<UUID, Position> previous = new HashMap<>();
    private final Tickets tickets = new Tickets();
    private List<Target> ready = List.of();
    private Scheduler.Ticket planning;
    private long tick;
    private int requested, throttled;

    static final class Tickets {
        private record Lease(long expires, Runnable release) {}
        private final Map<Key, Lease> active = new HashMap<>();

        int admit(List<Target> targets, long tick, Function<Target, Runnable> acquire) {
            int added = 0;
            for (Target target : targets) {
                if (added == 2 || active.size() >= 6) break;
                if (active.containsKey(target.key())) continue;
                Runnable release = acquire.apply(target);
                if (release == null) continue;
                active.put(target.key(), new Lease(tick + LIFETIME, release));
                added++;
            }
            return added;
        }

        void expire(long tick) {
            active.values().removeIf(lease -> {
                if (tick < lease.expires()) return false;
                lease.release().run();
                return true;
            });
        }
    }

    void endTick(MinecraftServer server, Scheduler scheduler, boolean spareTime) {
        tick++;
        tickets.expire(tick);
        if (!ready.isEmpty()) {
            if (spareTime) requested += tickets.admit(ready, tick, target -> request(server, target));
            else throttled++;
            ready = List.of();
        }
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
            LogUtils.getLogger().info("ForgeScale prefetch 1200 ticks: requested={} active={} throttled={}",
                requested, tickets.active.size(), throttled);
            requested = throttled = 0;
        }
        if (motions.isEmpty()) return;
        if (!spareTime) {
            throttled++;
            return;
        }
        long sampled = tick;
        var priority = motions.stream().anyMatch(m -> m.to().gliding())
            ? Scheduler.Priority.URGENT : Scheduler.Priority.NORMAL;
        try {
            planning = scheduler.submit(priority, new ChunkPlanner(motions, players.m_11312_()),
                () -> tick - sampled < ChunkPlanner.INTERVAL, plan -> ready = plan);
        } catch (RejectedExecutionException full) {
            throttled++;
        }
    }

    private static Position position(ServerPlayer player) {
        return new Position(player.m_20148_(), player.m_284548_().m_46472_().m_135782_().toString(),
            player.m_20185_(), player.m_20189_(), player.m_21255_());
    }

    private static Runnable request(MinecraftServer server, Target target) {
        Key key = target.key();
        ServerPlayer player = server.m_6846_().m_11259_(target.origin().player());
        if (player == null || !target.valid(position(player))) return null;
        ServerLevel level = player.m_284548_();
        var pos = new ChunkPos(key.x(), key.z());
        if (!level.m_6857_().m_61927_(pos)) return null;
        var chunks = level.m_7726_();
        if (chunks.m_7131_(key.x(), key.z()) != null) return null;
        // getChunkFuture can managedBlock on this thread. Let Minecraft service a FULL ticket instead.
        chunks.m_8387_(TYPE, pos, 0, pos.m_45588_());
        return () -> chunks.m_8438_(TYPE, pos, 0, pos.m_45588_());
    }

    void close() {
        if (planning != null) planning.cancel();
        tickets.expire(Long.MAX_VALUE);
    }
}
