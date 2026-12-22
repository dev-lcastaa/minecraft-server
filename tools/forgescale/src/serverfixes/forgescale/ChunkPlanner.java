package serverfixes.forgescale;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

record ChunkPlanner(List<Motion> motions, int viewDistance, boolean corridor) implements Scheduler.Snapshot<List<ChunkPlanner.Target>> {
    static final int INTERVAL = 5;

    record Position(UUID player, String dimension, double x, double z, boolean gliding) {}
    record Motion(Position from, Position to) {}
    record Key(String dimension, int x, int z) {}
    record Target(Key key, Position origin, double arrival) {
        boolean valid(Position now) {
            return origin.player().equals(now.player()) && origin.dimension().equals(now.dimension())
                && origin.gliding() == now.gliding()
                && Math.hypot(origin.x() - now.x(), origin.z() - now.z()) <= 16;
        }
    }

    ChunkPlanner {
        motions = List.copyOf(motions);
    }

    static List<Target> imminent(Position pos, double vx, double vz) {
        return imminent(pos, vx, vz, 8, 1);
    }

    static List<Target> imminent(Position pos, double vx, double vz, int ticks, int viewDistance) {
        if (!pos.gliding() || !Double.isFinite(vx) || !Double.isFinite(vz)) return List.of();
        var from = new Position(pos.player(), pos.dimension(), pos.x() - vx * INTERVAL, pos.z() - vz * INTERVAL, true);
        return new ChunkPlanner(List.of(new Motion(from, pos)), viewDistance, true).project(ticks);
    }

    @Override public List<Target> compute() {
        return project(Double.POSITIVE_INFINITY);
    }

    private List<Target> project(double ticks) {
        var targets = new ArrayList<Target>();
        for (Motion motion : motions) {
            Position from = motion.from(), to = motion.to();
            if (!from.dimension().equals(to.dimension()) || !from.player().equals(to.player())) continue;
            double dx = to.x() - from.x(), dz = to.z() - from.z();
            double distance = Math.hypot(dx, dz);
            double speed = distance / INTERVAL;
            // Ignore walking, jitter and large jumps such as teleports.
            if (!(speed >= 0.5 && speed <= 8)) continue;
            double horizon = speed * (to.gliding() ? 60 : 30) + (to.gliding() ? 64 : 0);
            double reach = Math.min(ticks * speed, Math.min(horizon, 16 * Math.min(viewDistance + 3, 16)));
            var seen = new HashSet<Key>();
            double lastX = to.x(), lastZ = to.z();
            seen.add(new Key(to.dimension(), chunk(lastX), chunk(lastZ)));
            for (double offset = 4; offset <= reach; offset += 4) {
                double x = to.x() + offset * dx / distance, z = to.z() + offset * dz / distance;
                var center = new Key(to.dimension(), chunk(x), chunk(z));
                if (seen.add(center)) targets.add(new Target(center, to, offset / speed));
                if (corridor) {
                    // Sweep the whole segment, including both sides of diagonal chunk crossings.
                    for (int cx = chunk(Math.min(lastX, x) - 2); cx <= chunk(Math.max(lastX, x) + 2); cx++) {
                        for (int cz = chunk(Math.min(lastZ, z) - 2); cz <= chunk(Math.max(lastZ, z) + 2); cz++) {
                            var key = new Key(to.dimension(), cx, cz);
                            if (seen.add(key)) targets.add(new Target(key, to, offset / speed));
                        }
                    }
                }
                lastX = x;
                lastZ = z;
            }
        }
        targets.sort(Comparator.comparingDouble(Target::arrival));
        return List.copyOf(targets);
    }

    private static int chunk(double coordinate) {
        return (int) Math.floor(coordinate / 16);
    }
}
