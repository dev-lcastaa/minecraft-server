package serverfixes.forgescale;

import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;

// The "@e" filter. Vanilla checks isAlive, which reads the entity's health, before every other
// filter. Here the other filters run first, in their own order, and only survivors are checked.
public final class AliveLast<T> implements Predicate<T> {
    private final Predicate<T> filters;
    private final Predicate<T> alive;

    private AliveLast(Predicate<T> filters, Predicate<T> alive) {
        this.filters = filters;
        this.alive = alive;
    }

    // Replaces "Entity::isAlive" in EntitySelectorParser.
    public static Predicate<Entity> create() {
        return of(Entity::m_6084_);
    }

    static <T> Predicate<T> of(Predicate<T> alive) {
        return TypedEntityMap.ENABLED ? new AliveLast<>(null, alive) : alive;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Predicate<T> and(Predicate<? super T> other) {
        Predicate<T> next = (Predicate<T>) other;
        return new AliveLast<>(filters == null ? next : filters.and(next), alive);
    }

    @Override
    public boolean test(T value) {
        return (filters == null || filters.test(value)) && alive.test(value);
    }
}
