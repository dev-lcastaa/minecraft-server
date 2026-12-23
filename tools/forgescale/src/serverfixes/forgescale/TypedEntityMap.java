package serverfixes.forgescale;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityTypeTest;

// EntityLookup's id map with a second view per entity type, so "@e[type=...]" visits only that type.
// Each view keeps the main map's insertion order, which selector results depend on.
public final class TypedEntityMap<V> extends Int2ObjectLinkedOpenHashMap<V> {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.fastSelectors");

    private final Map<Object, Int2ObjectLinkedOpenHashMap<V>> types = new IdentityHashMap<>();
    private final Int2ObjectLinkedOpenHashMap<Object> typeOf = new Int2ObjectLinkedOpenHashMap<>();

    // Replaces "new Int2ObjectLinkedOpenHashMap" in the EntityLookup constructor.
    public static <V> Int2ObjectMap<V> create() {
        if (SolidEntities.ENABLED) SolidEntities.tracking();
        return ENABLED || SolidEntities.ENABLED ? new TypedEntityMap<V>() : new Int2ObjectLinkedOpenHashMap<V>();
    }

    // EntityLookup only changes its map through put and remove.
    @Override
    public V put(int id, V value) {
        V old = super.put(id, value);
        if (old != null) SolidEntities.removed(old);
        SolidEntities.added(value);
        Object type = typeKey(value);
        Object previous = type == null ? typeOf.remove(id) : typeOf.put(id, type);
        if (previous != null && previous != type) types.get(previous).remove(id);
        if (type != null) types.computeIfAbsent(type, ignored -> new Int2ObjectLinkedOpenHashMap<>()).put(id, value);
        return old;
    }

    @Override
    public V remove(int id) {
        Object type = typeOf.remove(id);
        if (type != null) types.get(type).remove(id);
        V old = super.remove(id);
        if (old != null) SolidEntities.removed(old);
        return old;
    }

    Object typeKey(V value) {
        return value instanceof Entity entity ? entity.m_6095_() : value instanceof Keyed keyed ? keyed.key() : null;
    }

    // Lets tests index values without building entities.
    interface Keyed {
        Object key();
    }

    Iterable<V> of(Object type) {
        var view = types.get(type);
        return view == null ? java.util.List.of() : view.values();
    }

    // Called at the head of EntityLookup.getEntities. False leaves the vanilla full scan to run.
    @SuppressWarnings("unchecked")
    public static <T extends EntityAccess, U extends T> boolean visit(
            Object map, EntityTypeTest<T, U> test, AbortableIterationConsumer<U> consumer) {
        // A subclass of EntityType may match more than its own type, so only the class itself qualifies.
        if (!ENABLED || !(map instanceof TypedEntityMap<?> typed) || test.getClass() != EntityType.class) return false;
        for (Object value : typed.of(test)) {
            U match = test.m_141992_((T) value);
            if (match != null && consumer.m_260972_(match).m_261146_()) break;
        }
        return true;
    }
}
