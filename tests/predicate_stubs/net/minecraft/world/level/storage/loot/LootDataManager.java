package net.minecraft.world.level.storage.loot;

public class LootDataManager implements LootDataResolver {
    public Object target;
    public int lookups;

    @Override
    @SuppressWarnings("unchecked")
    public <T> T m_278789_(LootDataType<T> type, net.minecraft.resources.ResourceLocation id) {
        lookups++;
        return (T) target;
    }
}
