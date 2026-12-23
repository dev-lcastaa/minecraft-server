package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;
import java.util.function.Predicate;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;

// Tests a large "@e" selector's filters on several cores while the server thread waits, then adds the
// matches in scan order. Only filters that read and never write qualify; anything else runs as before.
public final class ParallelSelect {
    public static final boolean ENABLED = Boolean.getBoolean("forgescale.parallelSelectors");
    // Below this many candidates, waking workers costs more than it saves.
    static final int THRESHOLD = 256;
    private static final int SLICE = 64;
    private static final String VANILLA = "net.minecraft.commands.arguments.selector.";

    private static final ClassValue<Boolean> READ_ONLY = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return readOnly(type, VANILLA);
        }
    };

    private static volatile Thread owner;
    private static ForkJoinPool pool;
    private static long parallel, serial, candidates;

    static boolean readOnly(Class<?> filter) {
        return READ_ONLY.get(filter);
    }

    // A vanilla selector lambda, told apart by what it captured: "nbt=" holds a CompoundTag and saves
    // the whole entity, "predicate=" holds a ResourceLocation and runs datapack or mod conditions.
    static boolean readOnly(Class<?> filter, String packageName) {
        if (!filter.getName().startsWith(packageName)) return false;
        for (var field : filter.getDeclaredFields()) {
            var captured = field.getType().getName();
            if (captured.equals("net.minecraft.nbt.CompoundTag")
                    || captured.equals("net.minecraft.resources.ResourceLocation")) return false;
        }
        return true;
    }

    static void start() {
        owner = Thread.currentThread();
        if (ENABLED) pool = new ForkJoinPool(Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() - 2)));
    }

    static void stop() {
        owner = null;
        if (pool != null) pool.shutdown();
        pool = null;
    }

    // Called at the head of ServerLevel.getEntities. False leaves vanilla to run the whole query.
    @SuppressWarnings("unchecked")
    public static <T extends Entity> boolean query(LevelEntityGetter<Entity> entities, EntityTypeTest<Entity, T> type,
            Predicate<? super T> filter, List<? super T> into, int limit) {
        if (!ENABLED || pool == null || Thread.currentThread() != owner || limit != Integer.MAX_VALUE
                || !(filter instanceof AliveLast<?> vanilla) || !vanilla.parallel) return false;
        var found = new ArrayList<T>();
        entities.m_142690_(type, value -> {
            found.add(value);
            return AbortableIterationConsumer.Continuation.CONTINUE;
        });
        candidates += found.size();
        if (found.size() < THRESHOLD) {
            serial++;
            for (T value : found) if (filter.test(value)) into.add(value);
        } else {
            parallel++;
            // Player filters such as advancements can create data, so players stay on this thread.
            filter(pool, found, filter, value -> value instanceof Player, into);
        }
        return true;
    }

    static <T> void filter(ForkJoinPool workers, List<T> values, Predicate<? super T> filter,
            Predicate<? super T> keepHere, List<? super T> into) {
        var matched = new boolean[values.size()];
        var here = new ArrayList<Integer>();
        for (int i = 0; i < values.size(); i++) if (keepHere.test(values.get(i))) here.add(i);
        var skipped = new boolean[values.size()];
        for (int i : here) skipped[i] = true;
        workers.invoke(slice(values, filter, skipped, matched, 0, values.size()));
        for (int i : here) matched[i] = filter.test(values.get(i));
        for (int i = 0; i < matched.length; i++) if (matched[i]) into.add(values.get(i));
    }

    private static <T> RecursiveAction slice(List<T> values, Predicate<? super T> filter, boolean[] skipped,
            boolean[] matched, int from, int to) {
        return new RecursiveAction() {
            @Override protected void compute() {
                if (to - from > SLICE) {
                    int middle = (from + to) >>> 1;
                    invokeAll(slice(values, filter, skipped, matched, from, middle),
                        slice(values, filter, skipped, matched, middle, to));
                    return;
                }
                for (int i = from; i < to; i++) if (!skipped[i]) matched[i] = filter.test(values.get(i));
            }
        };
    }

    static void report() {
        if (!ENABLED) return;
        LogUtils.getLogger().info("ForgeScale parallel selectors: parallel={} serial={} candidates={}",
            parallel, serial, candidates);
        parallel = serial = candidates = 0;
    }
}
