package serverfixes.forgescale;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Arrays;

// Entity data items are added while an entity is built and then read constantly. Vanilla takes a
// read lock for every read; here reads use a copy-on-write array indexed by the small data id.
public final class EntityDataMap<V> extends Int2ObjectOpenHashMap<V> {
    static final boolean ENABLED = Boolean.getBoolean("forgescale.lockFreeEntityData");

    private volatile Object[] items = new Object[0];

    // Replaces "new Int2ObjectOpenHashMap" in the SynchedEntityData constructor.
    public static <V> Int2ObjectMap<V> create() {
        return ENABLED ? new EntityDataMap<V>() : new Int2ObjectOpenHashMap<V>();
    }

    @Override
    @SuppressWarnings("unchecked")
    public V get(int id) {
        var current = items;
        if (id >= 0 && id < current.length && current[id] != null) return (V) current[id];
        // Missing, or added by a path other than put: read the backing map safely.
        synchronized (this) {
            return super.get(id);
        }
    }

    @Override
    public synchronized V put(int id, V value) {
        V old = super.put(id, value);
        if (id >= 0) publish(id, value);
        return old;
    }

    @Override
    public synchronized V remove(int id) {
        V old = super.remove(id);
        if (id >= 0 && id < items.length) publish(id, null);
        return old;
    }

    @Override
    public synchronized void clear() {
        super.clear();
        items = new Object[0];
    }

    private void publish(int id, Object value) {
        var next = Arrays.copyOf(items, Math.max(items.length, id + 1));
        next[id] = value;
        items = next;
    }
}
