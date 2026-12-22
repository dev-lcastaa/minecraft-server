package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;

final class AdaptiveWorkers {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.adaptiveWorkers");
    // The concurrent pipeline admits more same-level jobs; let ready worldgen work use them.
    static final int WORLDGEN_MAX = GenerationLane.PIPELINE ? Math.max(4, GenerationLane.PARALLELISM) : 4;
    private final ChunkWorkers terrain, worldgen;
    private final OperatingSystemMXBean cpu;
    private int ticks, idle, pressure, cooldown, overloaded;
    private int terrainDepth, worldgenDepth, ownerDepth;
    private double average = -1;
    private boolean unavailable;

    AdaptiveWorkers(ChunkWorkers terrain, ChunkWorkers worldgen, OperatingSystemMXBean cpu) {
        this.terrain = terrain;
        this.worldgen = worldgen;
        this.cpu = cpu;
    }

    static AdaptiveWorkers start(ChunkWorkers terrain, ChunkWorkers worldgen) {
        if (!ENABLED) return null;
        if (terrain == null || worldgen == null ||
                !(ManagementFactory.getOperatingSystemMXBean() instanceof OperatingSystemMXBean cpu)) {
            LogUtils.getLogger().warn("ForgeScale adaptive workers require both generation pools and JVM CPU metrics");
            return null;
        }
        int processors = cpu.getAvailableProcessors();
        LogUtils.getLogger().info("ForgeScale adaptive workers enabled, processors={}", processors);
        var policy = new AdaptiveWorkers(terrain, worldgen, cpu);
        policy.adjust(processors, cpu.getCpuLoad(), 0, 0);
        return policy;
    }

    void tick() {
        terrainDepth += terrain.pressure();
        worldgenDepth += worldgen.pressure();
        ownerDepth += GenerationLane.backlog();
        if (++ticks < 20) return;
        // Round up so even short bursts prevent the idle timer from expiring.
        adjust(cpu.getAvailableProcessors(), cpu.getCpuLoad(), (terrainDepth + 19) / 20,
            (worldgenDepth + 19) / 20, ownerDepth / 20);
        ticks = terrainDepth = worldgenDepth = ownerDepth = 0;
    }

    void adjust(int processors, double load, int tq, int wq) {
        adjust(processors, load, tq, wq, 0);
    }

    void adjust(int processors, double load, int tq, int wq, int pending) {
        int t = terrain.threads(), w = worldgen.threads();
        int budget = Math.max(2, processors - 1);
        int floor = budget >= 4 ? 2 : 1;
        if (!(load >= 0 && load <= 1)) {
            if (!unavailable) LogUtils.getLogger().warn("ForgeScale CPU load unavailable; suspending scale-up");
            unavailable = true;
        } else unavailable = false;
        average = unavailable ? -1 : average < 0 ? load : (average * 3 + load) / 4;
        overloaded = load >= .90 ? Math.min(3, overloaded + 1) : 0;
        idle = tq == 0 && wq == 0 ? Math.min(10, idle + 1) : 0;
        if (cooldown > 0) cooldown--;
        // Let ready dependencies use spare cores sooner when the owner is backed up.
        // Owner depth alone cannot justify adding parallel workers.
        int threshold = pending >= 16 ? 2 : 1;
        int demand = unavailable || load >= .90 || average >= .72 || (tq * threshold < t && wq * threshold < w) ? 0
            : tq * w >= wq * t ? 1 : -1;
        pressure = demand == 0 || Integer.signum(pressure) != demand ? demand
            : demand * Math.min(3, Math.abs(pressure) + 1);
        if (t + w > budget) {
            w = Math.min(w, budget - floor);
            t = Math.min(t, budget - w);
        } else if (overloaded >= 3 || idle >= 10 || unavailable) {
            if (w > floor && (t <= floor || wq <= tq)) w--;
            else if (t > floor) t--;
        } else if (cooldown == 0 && Math.abs(pressure) == 3) {
            boolean favorTerrain = pressure > 0;
            if (favorTerrain && t < 6 && (t + w < budget || (w > floor && wq == 0))) {
                if (t + w >= budget) w--;
                t++;
            } else if (!favorTerrain && w < WORLDGEN_MAX && (t + w < budget || (t > floor && tq == 0))) {
                if (t + w >= budget) t--;
                w++;
            }
        }
        if (t == terrain.threads() && w == worldgen.threads()) return;
        cooldown = 10;
        pressure = 0;
        if (w < worldgen.threads()) worldgen.resize(w);
        if (t != terrain.threads()) terrain.resize(t);
        if (w != worldgen.threads()) worldgen.resize(w);
        LogUtils.getLogger().info("ForgeScale scale terrain={} worldgen={} cpu={} budget={} terrainQueue={} worldgenQueue={} smoothedCpu={}",
            t, w, load, budget, tq, wq, average);
    }
}
