package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraftforge.registries.ForgeRegistries;

// Measures vanilla path searches so their real cost is known before any of them move off-thread.
public final class PathTrace {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.pathTrace");

    private static final class Cost {
        long calls, nanos;
    }

    record Window(long calls, long nanos, long maxNanos, long noPath, long offThread,
                  Map<EntityType<?>, long[]> types) {}

    private static final Map<EntityType<?>, Cost> types = new HashMap<>();
    private static long calls, nanos, maxNanos, noPath, offThread;
    private static volatile Thread owner;

    static void start() {
        owner = Thread.currentThread();
        drain();
    }

    // Called from the PathFinder hook, possibly by mods that search on their own threads.
    public static long begin() {
        return ENABLED || PathBudget.NANOS > 0 ? System.nanoTime() : 0;
    }

    public static void end(Path path, Mob mob, long started) {
        if (started == 0) return;
        long elapsed = System.nanoTime() - started;
        PathBudget.spend(elapsed);
        if (ENABLED) record(mob.m_6095_(), elapsed, path == null, Thread.currentThread() != owner);
    }

    static synchronized void record(EntityType<?> type, long elapsed, boolean failed, boolean foreign) {
        calls++;
        nanos += elapsed;
        maxNanos = Math.max(maxNanos, elapsed);
        if (failed) noPath++;
        if (foreign) offThread++;
        var cost = types.computeIfAbsent(type, ignored -> new Cost());
        cost.calls++;
        cost.nanos += elapsed;
    }

    static synchronized Window drain() {
        var copy = new HashMap<EntityType<?>, long[]>();
        types.forEach((type, cost) -> copy.put(type, new long[] {cost.calls, cost.nanos}));
        var window = new Window(calls, nanos, maxNanos, noPath, offThread, copy);
        types.clear();
        calls = nanos = maxNanos = noPath = offThread = 0;
        return window;
    }

    static void report(int ticks) {
        if (!ENABLED) return;
        var window = drain();
        var top = window.types.entrySet().stream()
            .sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1])).limit(5)
            .map(entry -> String.format(Locale.ROOT, "%s calls=%d ms=%.1f",
                ForgeRegistries.ENTITY_TYPES.getKey(entry.getKey()), entry.getValue()[0], entry.getValue()[1] / 1e6))
            .collect(Collectors.joining(", "));
        LogUtils.getLogger().info("ForgeScale pathfinding: calls={} msPerTick={} maxUs={} noPath={} offThread={} top=[{}]",
            window.calls, String.format(Locale.ROOT, "%.3f", window.nanos / 1e6 / ticks),
            window.maxNanos / 1000, window.noPath, window.offThread, top);
    }
}
