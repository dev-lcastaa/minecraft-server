package serverfixes.overhaul;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.wrapper.RecipeWrapper;

public final class CopperPotInventory {
    private static final String VERSION_TAG = "CopperPotInventoryVersion";
    private static final int COMPOUND_TAG_TYPE = 10;
    private static final int INVENTORY_SIZE = 9;

    private CopperPotInventory() {}

    public static void migrateLegacyInventory(CompoundTag tag) {
        if (tag.m_128451_(VERSION_TAG) >= 1) return;
        if (tag.m_128425_("Inventory", COMPOUND_TAG_TYPE)) {
            CompoundTag inventory = tag.m_128469_("Inventory");
            ListTag items = inventory.m_128437_("Items", COMPOUND_TAG_TYPE);
            for (int i = 0; i < items.size(); i++) {
                CompoundTag stack = items.m_128728_(i);
                int slot = stack.m_128445_("Slot") & 0xFF;
                if (slot >= 4 && slot < 7) stack.m_128344_("Slot", (byte) (slot + 2));
            }
            inventory.m_128405_("Size", INVENTORY_SIZE);
            tag.m_128365_("Inventory", inventory);
        }
        tag.m_128405_(VERSION_TAG, 1);
    }

    public static CompoundTag markCurrentInventory(CompoundTag tag) {
        tag.m_128405_(VERSION_TAG, 1);
        return tag;
    }

    public static RecipeWrapper createRecipeWrapper(ItemStackHandler inventory) {
        ItemStackHandler slots = new ItemStackHandler(INVENTORY_SIZE);
        for (int slot = 0; slot < INVENTORY_SIZE; slot++) {
            slots.setStackInSlot(slot, inventory.getStackInSlot(slot));
        }
        return new RecipeWrapper(slots);
    }
}
