package serverfixes.forgescale;

// A predicate that names another predicate looks it up in a map on every test. The target cannot
// change while its LootDataManager lives, so each reference remembers it. A reload builds a new
// manager, which no longer matches. Also switches recursion tracking to identity comparison.
public final class PredicateRefs {
    public static final boolean ENABLED = Boolean.getBoolean("forgescale.predicateRefs");
    private static final String MANAGER = "net.minecraft.world.level.storage.loot.LootDataManager";

    // Implemented by ConditionReference through the coremod.
    public interface Cached {
        Entry forgescale$get();
        void forgescale$set(Entry entry);
    }

    public record Entry(Object resolver, Object value) {}

    public static Object cached(Cached reference, Object resolver) {
        Entry entry = reference.forgescale$get();
        return entry != null && entry.resolver == resolver ? entry.value : null;
    }

    // Returns the looked-up value. Missing targets and unknown resolvers are never remembered.
    public static Object remember(Object value, Object resolver, Cached reference) {
        if (ENABLED && value != null && resolver.getClass().getName().equals(MANAGER))
            reference.forgescale$set(new Entry(resolver, value));
        return value;
    }

    // LootContext.VisitedEntry is a record: its hash walks the data type's parsers on every use.
    public static int hash(Object type, Object value) {
        return 31 * System.identityHashCode(type) + System.identityHashCode(value);
    }
}
