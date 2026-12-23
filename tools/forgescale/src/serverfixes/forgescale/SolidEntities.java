package serverfixes.forgescale;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

// Entity movement asks for every nearby entity to find the few that are solid. Only a class that
// overrides canBeCollidedWith can be, unless the mover has its own canCollideWith rules. This keeps
// those entities and answers "none" without the search; every other case runs vanilla.
public final class SolidEntities {
    // With many candidates the linear check could cost more than the search it replaces.
    static final int LIMIT = 256;

    private static final ClassValue<Boolean> SOLID = overrides("m_5829_");
    private static final ClassValue<Boolean> OWN_RULES = overrides("m_7337_", Entity.class);
    public static final boolean ENABLED = Boolean.getBoolean("forgescale.solidLookup") && named();
    private static final Set<Entity> solids = ConcurrentHashMap.newKeySet();
    private static volatile boolean tracking;
    private static volatile Thread owner;

    private static ClassValue<Boolean> overrides(String name, Class<?>... parameters) {
        return new ClassValue<>() {
            @Override protected Boolean computeValue(Class<?> type) {
                for (var current = type; current != Entity.class; current = current.getSuperclass()) {
                    if (current == null) return true;
                    try {
                        current.getDeclaredMethod(name, parameters);
                        return true;
                    } catch (NoSuchMethodException inherited) {
                        continue;
                    } catch (Throwable unreadable) {
                        // A class that cannot be inspected is treated as overriding.
                        return true;
                    }
                }
                return false;
            }
        };
    }

    // The override checks only mean something if these are the runtime method names.
    private static boolean named() {
        try {
            Entity.class.getDeclaredMethod("m_5829_");
            Entity.class.getDeclaredMethod("m_7337_", Entity.class);
            return true;
        } catch (NoSuchMethodException | RuntimeException | LinkageError missing) {
            return false;
        }
    }

    static boolean solid(Class<?> type) { return SOLID.get(type); }

    static boolean ownRules(Class<?> type) { return OWN_RULES.get(type); }

    static void start() {
        owner = Thread.currentThread();
    }

    static void stop() {
        owner = null;
        solids.clear();
    }

    // Set once the entity index is really installed. Without it the set would be empty, not complete.
    static void tracking() {
        tracking = true;
    }

    static void added(Object value) {
        if (ENABLED && value instanceof Entity entity && solid(entity.getClass())) solids.add(entity);
    }

    static void removed(Object value) {
        if (ENABLED && value instanceof Entity entity && solid(entity.getClass())) solids.remove(entity);
    }

    // Called at the head of EntityGetter.getEntityCollisions. True means the result is surely empty.
    public static boolean none(Object getter, Entity mover, AABB box) {
        if (!ENABLED || !tracking || Thread.currentThread() != owner || !(getter instanceof ServerLevel level)
                || solids.size() > LIMIT || mover != null && ownRules(mover.getClass())) return false;
        // Parts of multi-part entities are searched from their own list, not the entity index.
        for (var part : level.getPartEntities()) if (solid(part.getClass())) return false;
        return clear(solids, entity -> entity.m_9236_() == level, Entity::m_20191_, box);
    }

    static <T> boolean clear(Collection<T> candidates, Predicate<T> here, Function<T, AABB> boxOf, AABB box) {
        // Vanilla grows the query box by this much before testing for overlap.
        var query = box.m_82400_(1.0E-7);
        for (T candidate : candidates)
            if (here.test(candidate) && boxOf.apply(candidate).m_82381_(query)) return false;
        return true;
    }
}
