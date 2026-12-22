package serverfixes.forgescale;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

record ChunkPlanner(List<Motion> motions, int viewDistance) implements Scheduler.Snapshot<List<ChunkPlanner.Target>> {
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

    @Override public List<Target> compute() {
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
            double reach = Math.min(horizon, 16 * Math.min(viewDistance + 3, 16));
            int lastX = chunk(to.x()), lastZ = chunk(to.z());
            for (double offset = 4; offset <= reach; offset += 4) {
                int x = chunk(to.x() + offset * dx / distance);
                int z = chunk(to.z() + offset * dz / distance);
                if (lastX == x && lastZ == z) continue;
                targets.add(new Target(new Key(to.dimension(), x, z), to, offset / speed));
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
