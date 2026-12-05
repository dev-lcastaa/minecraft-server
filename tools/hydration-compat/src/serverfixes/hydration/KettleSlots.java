package serverfixes.hydration;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.wrapper.RecipeWrapper;

/**
 * The kettle gets a 2x2 ingredient grid. Farmer's Respite keeps inputs in inventory slots 0 and 1, so the two new
 * inputs are appended as slots 5 and 6; existing kettles keep their drink, container and output slots untouched.
 */
public final class KettleSlots {
    public static final int INPUTS = 4;
    public static final int SIZE = 7;
    private static final int[] SLOTS = {0, 1, 5, 6};

    private KettleSlots() { }

    /** Maps ingredient index 0..3 (top-left, top-right, bottom-left, bottom-right) to its inventory slot. */
    public static int inputSlot(int input) {
        return SLOTS[input];
    }

    public static boolean isInput(int slot) {
        return slot == 0 || slot == 1 || slot == 5 || slot == 6;
    }

    public static ItemStack input(ItemStackHandler inventory, int input) {
        int slot = SLOTS[input];
        return slot < inventory.getSlots() ? inventory.getStackInSlot(slot) : ItemStack.f_41583_;
    }

    public static ItemStack input(RecipeWrapper inventory, int input) {
        int slot = SLOTS[input];
        return slot < inventory.m_6643_() ? inventory.m_8020_(slot) : ItemStack.f_41583_;
    }

    public static void setInput(ItemStackHandler inventory, int input, ItemStack stack) {
        int slot = SLOTS[input];
        if (slot < inventory.getSlots()) inventory.setStackInSlot(slot, stack);
    }

    /** ItemStackHandler resizes itself to the saved Size, which would shrink pre-existing kettles back to 5 slots. */
    public static CompoundTag inventoryTag(CompoundTag tag) {
        if (!tag.m_128441_("Size") || tag.m_128451_("Size") >= SIZE) return tag;
        CompoundTag copy = tag.m_6426_();
        copy.m_128405_("Size", SIZE);
        return copy;
    }
}
