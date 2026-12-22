package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;

final class AdaptiveWorkers {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.adaptiveWorkers");
    private final ChunkWorkers terrain, worldgen;
    private final OperatingSystemMXBean cpu;
    private int ticks, idle, pressure, cooldown;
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
        policy.adjust(processors, 0, 0, 0);
        return policy;
    }

    void tick() {
        if (++ticks % 20 != 0) return;
        adjust(cpu.getAvailableProcessors(), cpu.getCpuLoad(), terrain.pressure(), worldgen.pressure());
    }

    void adjust(int processors, double load, int tq, int wq) {
        int t = terrain.threads(), w = worldgen.threads();
        int budget = Math.max(2, processors - 1);
        int floor = budget >= 4 ? 2 : 1;
        if (!(load >= 0 && load <= 1)) {
            if (!unavailable) LogUtils.getLogger().warn("ForgeScale CPU load unavailable; suspending scale-up");
            unavailable = true;
        } else unavailable = false;
        idle = tq == 0 && wq == 0 ? Math.min(5, idle + 1) : 0;
        if (cooldown > 0) cooldown--;
        int demand = unavailable || load >= 0.72 || Math.max(tq, wq) < 2 ? 0 : tq >= wq ? 1 : -1;
        pressure = demand == 0 || Integer.signum(pressure) != demand ? demand
            : demand * Math.min(2, Math.abs(pressure) + 1);
        if (t + w > budget) {
            w = Math.min(w, budget - floor);
            t = Math.min(t, budget - w);
        } else if (load >= 0.90 || idle >= 5 || unavailable) {
            if (w > floor && (t <= floor || wq <= tq)) w--;
            else if (t > floor) t--;
        } else if (cooldown == 0 && Math.abs(pressure) == 2) {
            boolean favorTerrain = tq >= wq;
            if (favorTerrain && t < 6 && (t + w < budget || (w > floor && wq == 0))) {
                if (t + w >= budget) w--;
                t++;
            } else if (!favorTerrain && w < 4 && (t + w < budget || (t > floor && tq == 0))) {
                if (t + w >= budget) t--;
                w++;
            }
        }
        if (t == terrain.threads() && w == worldgen.threads()) return;
        // Never delay quota or overload reductions, but avoid reversing them on one quiet sample.
        cooldown = 3;
        pressure = 0;
        if (w < worldgen.threads()) worldgen.resize(w);
        if (t != terrain.threads()) terrain.resize(t);
        if (w != worldgen.threads()) worldgen.resize(w);
        LogUtils.getLogger().info("ForgeScale scale terrain={} worldgen={} cpu={} budget={} terrainQueue={} worldgenQueue={}",
            t, w, load, budget, tq, wq);
    }
}
