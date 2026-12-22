package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraftforge.event.entity.living.LivingEvent;

// Shadow only: compare short ground routes without taking navigation away from Forge.
final class PathProbe {
    private static final int SIDE = 9, CENTER = 40;
    private static final int[] STEPS = {-1, 1, -SIDE, SIDE};
    private final Thread owner = Thread.currentThread();
    private final ArrayList<Scheduler.Ticket> pending = new ArrayList<>();
    private int tick, attempts, submitted, delivered, matched, different, unreachable, stale, rejected;

    record Grid(long low, long high, int goal) implements Scheduler.Snapshot<int[]> {
        boolean open(int i) {
            return i < 64 ? (low & (1L << i)) != 0 : (high & (1L << (i - 64))) != 0;
        }

        @Override public int[] compute() {
            if (!open(CENTER) || !open(goal)) return new int[0];
            int[] previous = new int[SIDE * SIDE], queue = new int[SIDE * SIDE];
            Arrays.fill(previous, -1);
            queue[0] = previous[CENTER] = CENTER;
            int end = 1;
            for (int head = 0; head < end && previous[goal] == -1; head++) {
                int cell = queue[head];
                for (int step : STEPS) {
                    int next = cell + step;
                    if (next < 0 || next >= previous.length || previous[next] != -1 || !open(next)
                            || Math.abs(next % SIDE - cell % SIDE) > 1) continue;
                    previous[next] = cell;
                    queue[end++] = next;
                }
            }
            if (previous[goal] == -1) return new int[0];
            int size = 0;
            for (int cell = goal; cell != CENTER; cell = previous[cell]) size++;
            int[] route = new int[size];
            for (int cell = goal; cell != CENTER; cell = previous[cell]) route[--size] = cell;
            return route;
        }
    }

    private static Grid snapshot(ServerLevel level, BlockPos origin, int goal) {
        long low = 0, high = 0;
        var chunks = level.m_7726_();
        for (int i = 0; i < SIDE * SIDE; i++) {
            var feet = origin.m_7918_(i % SIDE - 4, 0, i / SIDE - 4);
            var chunk = chunks.m_7131_(feet.m_123341_() >> 4, feet.m_123343_() >> 4);
            if (chunk == null) return null;
            if (!chunk.m_8055_(feet).m_60795_() || !chunk.m_8055_(feet.m_7494_()).m_60795_()) continue;
            var floor = chunk.m_8055_(feet.m_7495_());
            if (!floor.m_60713_(Blocks.f_50069_) && !floor.m_60713_(Blocks.f_50440_)
                    && !floor.m_60713_(Blocks.f_50493_)) continue;
            if (i < 64) low |= 1L << i;
            else high |= 1L << (i - 64);
        }
        return new Grid(low, high, goal);
    }

    void capture(LivingEvent.LivingTickEvent event, Scheduler scheduler) {
        if (Thread.currentThread() != owner || attempts >= 2 || !(event.getEntity() instanceof Mob mob)
                || (mob.m_19879_() & 15) != (tick & 15) || !(mob.m_9236_() instanceof ServerLevel level)
                || !(mob.m_21573_() instanceof GroundPathNavigation nav) || nav.m_26571_()
                || mob.m_20205_() > 1 || mob.m_20191_().f_82292_ - mob.m_20191_().f_82289_ > 2) return;
        var path = nav.m_26570_();
        if (path == null || !path.m_77403_()) return;
        int index = path.m_77399_();
        int length = path.m_77398_();
        if (index < 0 || index >= length) return;
        var origin = mob.m_20183_().m_7949_();
        var goal = path.m_77396_(length - 1);
        if (goal.m_123342_() != origin.m_123342_()) return;
        int dx = goal.m_123341_() - origin.m_123341_(), dz = goal.m_123343_() - origin.m_123343_();
        if (Math.abs(dx) > 4 || Math.abs(dz) > 4 || (dx == 0 && dz == 0)) return;
        attempts++;
        var grid = snapshot(level, origin, CENTER + dx + SIDE * dz);
        if (grid == null || !grid.open(CENTER) || !grid.open(grid.goal)) return;
        UUID id = mob.m_20148_();
        try {
            pending.add(scheduler.submit(Scheduler.Priority.BACKGROUND, grid, () -> true,
                route -> compare(level, id, origin, goal, path, index, length, grid, route)));
            submitted++;
        } catch (RejectedExecutionException full) {
            rejected++;
        }
    }

    private void compare(ServerLevel level, UUID id, BlockPos origin, BlockPos goal, Path path, int index,
                         int length, Grid grid, int[] route) {
        delivered++;
        if (level.m_7654_().m_129880_(level.m_46472_()) != level || !(level.m_8791_(id) instanceof Mob mob)
                || mob.m_213877_() || !mob.m_20183_().equals(origin) || mob.m_21573_().m_26570_() != path
                || path.m_77399_() != index || path.m_77398_() != length || !goal.equals(path.m_77396_(length - 1))
                || !grid.equals(snapshot(level, origin, grid.goal))) {
            stale++;
        } else if (route.length == 0) unreachable++;
        else if (route.length == length - index) matched++;
        else different++;
    }

    void cancel() {
        for (var ticket : pending) ticket.cancel();
        pending.clear();
    }

    void advance() {
        cancel();
        attempts = 0;
        if (++tick % 1200 == 0) {
            LogUtils.getLogger().info("ForgeScale shadow paths: submitted={} delivered={} equalLength={} differentLength={} "
                + "unreachable={} stale={} rejected={}", submitted, delivered, matched, different, unreachable, stale, rejected);
            submitted = delivered = matched = different = unreachable = stale = rejected = 0;
        }
    }
}
