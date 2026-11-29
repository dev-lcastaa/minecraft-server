package net.serverfixes.inventory;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.registries.ForgeRegistries;

public final class ButcherDrops {
    private ButcherDrops() {}

    public static void drop(LevelAccessor world, double x, double y, double z, String id) {
        if (!(world instanceof ServerLevel level)) return;
        ResourceLocation key = new ResourceLocation(id);
        if (!ForgeRegistries.ITEMS.containsKey(key)) throw new IllegalStateException("Missing butchery drop " + id);
        ItemEntity entity = new ItemEntity(level, x, y, z, new ItemStack((Item) ForgeRegistries.ITEMS.getValue(key)));
        entity.m_32010_(10);
        level.m_7967_(entity);
    }
}
