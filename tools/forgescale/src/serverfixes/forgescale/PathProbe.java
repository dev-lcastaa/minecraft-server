package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;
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
    private final Thread owner = Thread.currentThread();
    private final ArrayList<Scheduler.Ticket> pending = new ArrayList<>();
    private int tick, attempts, submitted, delivered, matched, different, unreachable, stale, rejected;

    record Cell(int y, int cost, boolean overhead) {
        static final Cell BLOCKED = new Cell(0, -1, false);
    }

    private record Step(int index, int cost) implements Comparable<Step> {
        @Override public int compareTo(Step other) {
            return cost != other.cost ? Integer.compare(cost, other.cost) : Integer.compare(index, other.index);
        }
    }

    record Grid(List<Cell> cells, int goal, int height) implements Scheduler.Snapshot<int[]> {
        Grid { cells = List.copyOf(cells); }

        private boolean level(int index, int y) {
            var cell = cells.get(index);
            return cell.cost >= 0 && cell.y == y;
        }

        private boolean passable(int from, int to, int dx, int dz) {
            var a = cells.get(from);
            var b = cells.get(to);
            if (b.cost < 0 || Math.abs(a.y - b.y) > 1) return false;
            if (dx != 0 && dz != 0)
                return a.y == b.y && level(from + dx, a.y) && level(from + SIDE * dz, a.y);
            return a.y == b.y || (a.y < b.y ? a.overhead : b.overhead);
        }

        @Override public int[] compute() {
            if (!level(CENTER, 0) || cells.get(goal).cost < 0) return new int[0];
            int[] previous = new int[SIDE * SIDE], distance = new int[SIDE * SIDE];
            Arrays.fill(distance, Integer.MAX_VALUE);
            distance[CENTER] = 0;
            var queue = new PriorityQueue<Step>();
            queue.add(new Step(CENTER, 0));
            while (!queue.isEmpty()) {
                var step = queue.remove();
                int cell = step.index;
                if (cell == goal) break;
                if (step.cost != distance[cell]) continue;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    int x = cell % SIDE + dx, z = cell / SIDE + dz;
                    if (x < 0 || x >= SIDE || z < 0 || z >= SIDE || (dx == 0 && dz == 0)) continue;
                    int next = z * SIDE + x;
                    if (!passable(cell, next, dx, dz)) continue;
                    var dest = cells.get(next);
                    int cost = step.cost + (dx * dz == 0 ? 10 : 14) + dest.cost
                        + (dest.y == cells.get(cell).y ? 0 : 4);
                    if (cost < distance[next]) {
                        distance[next] = cost;
                        previous[next] = cell;
                        queue.add(new Step(next, cost));
                    }
                }
            }
            if (distance[goal] == Integer.MAX_VALUE) return new int[0];
            int size = 0;
            for (int cell = goal; cell != CENTER; cell = previous[cell]) size++;
            int[] route = new int[size];
            for (int cell = goal; cell != CENTER; cell = previous[cell]) route[--size] = cell;
            return route;
        }
    }

    private static int height(Mob mob) {
        var box = mob.m_20191_();
        double height = box.f_82292_ - box.f_82289_;
        if (mob.m_20205_() > 1 || height <= 0 || height > 2) return 0;
        return height <= 1 ? 1 : 2;
    }

    private static Grid snapshot(ServerLevel level, BlockPos origin, int goal, int height) {
        var cells = new ArrayList<Cell>(SIDE * SIDE);
        var chunks = level.m_7726_();
        for (int i = 0; i < SIDE * SIDE; i++) {
            var feet = origin.m_7918_(i % SIDE - 4, 0, i / SIDE - 4);
            var chunk = chunks.m_7131_(feet.m_123341_() >> 4, feet.m_123343_() >> 4);
            if (chunk == null) return null;
            int y = !chunk.m_8055_(feet).m_60795_() ? 1 : chunk.m_8055_(feet.m_7495_()).m_60795_() ? -1 : 0;
            var base = feet.m_7918_(0, y, 0);
            var floor = chunk.m_8055_(base.m_7495_());
            boolean slow = floor.m_60713_(Blocks.f_49994_);
            if ((!slow && !floor.m_60713_(Blocks.f_50069_) && !floor.m_60713_(Blocks.f_50440_)
                    && !floor.m_60713_(Blocks.f_50493_)) || !chunk.m_8055_(base).m_60795_()
                    || (height == 2 && !chunk.m_8055_(base.m_7494_()).m_60795_())) {
                cells.add(Cell.BLOCKED);
            } else {
                cells.add(new Cell(y, slow ? 4 : 0, chunk.m_8055_(base.m_7918_(0, height, 0)).m_60795_()));
            }
        }
        return new Grid(cells, goal, height);
    }

    void capture(LivingEvent.LivingTickEvent event, Scheduler scheduler, RegionQueries regions) {
        if (Thread.currentThread() != owner || attempts >= 2 || !(event.getEntity() instanceof Mob mob)
                || (mob.m_19879_() & 15) != (tick & 15) || !(mob.m_9236_() instanceof ServerLevel level)
                || !(mob.m_21573_() instanceof GroundPathNavigation nav) || nav.m_26571_()
                || height(mob) == 0) return;
        var path = nav.m_26570_();
        if (path == null || !path.m_77403_()) return;
        int index = path.m_77399_();
        int length = path.m_77398_();
        if (index < 0 || index >= length) return;
        var origin = mob.m_20183_().m_7949_();
        var goal = path.m_77396_(length - 1);
        int dy = goal.m_123342_() - origin.m_123342_();
        if (Math.abs(dy) > 1) return;
        int dx = goal.m_123341_() - origin.m_123341_(), dz = goal.m_123343_() - origin.m_123343_();
        if (Math.abs(dx) > 4 || Math.abs(dz) > 4 || (dx == 0 && dz == 0)) return;
        attempts++;
        var grid = snapshot(level, origin, CENTER + dx + SIDE * dz, height(mob));
        if (grid == null || !grid.level(CENTER, 0) || !grid.level(grid.goal, dy)) return;
        UUID id = mob.m_20148_();
        try {
            var priority = regions != null && regions.nearby(level, mob)
                ? Scheduler.Priority.NORMAL : Scheduler.Priority.BACKGROUND;
            pending.add(scheduler.submit(priority, grid, () -> true,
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
                || !path.m_77403_() || path.m_77399_() != index || path.m_77398_() != length
                || !goal.equals(path.m_77396_(length - 1))
                || height(mob) != grid.height || !grid.equals(snapshot(level, origin, grid.goal, grid.height))) {
            stale++;
        } else if (route.length == 0) unreachable++;
        else if (route.length == length - index - (origin.equals(path.m_77396_(index)) ? 1 : 0)) matched++;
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
