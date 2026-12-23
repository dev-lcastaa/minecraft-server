package net.minecraft.world.level.storage.loot;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

// Stand-in for ForgeScalePredicateRefsTest: the real class needs a running level.
public class LootContext {
    private final LootDataResolver resolver;
    private final Set<VisitedEntry> visited = new HashSet<>();

    public LootContext(LootDataResolver resolver) { this.resolver = resolver; }
    public LootDataResolver m_278643_() { return resolver; }
    public static VisitedEntry m_278785_(LootItemCondition condition) { return new VisitedEntry(condition); }
    public boolean m_278759_(VisitedEntry entry) { return visited.add(entry); }
    public void m_278639_(VisitedEntry entry) { visited.remove(entry); }

    public record VisitedEntry(Object value) {}
}
