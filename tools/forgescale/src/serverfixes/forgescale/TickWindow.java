package serverfixes.forgescale;

import java.util.Arrays;

final class TickWindow {
    record WorldSnapshot(int players, int gliding) {}
    record Report(long median, long p95, long p99, long max, int overBudget,
                  long maxLoop, long maxGap, WorldSnapshot slowestLoop, long loopP99) {}

    static final class Snapshot implements Scheduler.Snapshot<Report> {
        private final long[] ticks;
        private final long[] loops;
        private final long maxLoop;
        private final long maxGap;
        private final WorldSnapshot slowestLoop;

        private Snapshot(TickWindow window) {
            ticks = window.ticks.clone();
            loops = window.loops.clone();
            maxLoop = window.maxLoop;
            maxGap = window.maxGap;
            slowestLoop = window.slowestLoop;
        }

        @Override public Report compute() {
            long[] sorted = ticks.clone();
            Arrays.sort(sorted);
            long[] sortedLoops = loops.clone();
            Arrays.sort(sortedLoops);
            int over = 0;
            for (long duration : sorted) if (duration > 50_000_000L) over++;
            return new Report(sorted[599], sorted[1139], sorted[1187], sorted[1199], over,
                maxLoop, maxGap, slowestLoop, sortedLoops[1187]);
        }
    }

    private final long[] ticks = new long[1200];
    private final long[] loops = new long[ticks.length];
    private int count;
    private long maxLoop;
    private long maxGap;
    private WorldSnapshot slowestLoop;
    private long start;
    private long finish;
    private WorldSnapshot previous;

    void end(long now) {
        finish = now;
    }

    Snapshot begin(long now, WorldSnapshot world) {
        long tick = finish - start;
        long gap = now - finish;
        WorldSnapshot completed = previous;
        previous = world;
        start = now;
        if (completed == null) return null;
        if (gap >= 250_000_000L)
            com.mojang.logging.LogUtils.getLogger().warn("ForgeScale inter-tick gap (ms): {} players={} gliding={}",
                gap / 1_000_000, completed.players(), completed.gliding());
        loops[count] = tick + gap;
        ticks[count++] = tick;
        if (count == 1 || tick + gap > maxLoop) {
            maxLoop = tick + gap;
            slowestLoop = completed;
        }
        maxGap = Math.max(maxGap, gap);
        if (count < ticks.length) return null;
        Snapshot result = new Snapshot(this);
        count = 0;
        maxLoop = maxGap = 0;
        return result;
    }
}
