package serverfixes.skillet;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;

final class SkilletAutomationHandler implements IItemHandler {
    private final SkilletState state;

    SkilletAutomationHandler(SkilletState state) {
        this.state = state;
    }

    @Override public int getSlots() { return 19; }

    @Override public ItemStack getStackInSlot(int slot) {
        int internal = internalSlot(slot);
        return internal < 0 ? ItemStack.f_41583_ : state.inventory.getStackInSlot(internal);
    }

    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        int internal = internalSlot(slot);
        if (internal < 0 || slot >= 9) return stack;
        return state.inventory.insertItem(internal, stack, simulate);
    }

    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        int internal = internalSlot(slot);
        return internal < 0 ? ItemStack.f_41583_ : state.inventory.extractItem(internal, amount, simulate);
    }

    @Override public int getSlotLimit(int slot) {
        int internal = internalSlot(slot);
        return internal < 0 ? 0 : state.inventory.getSlotLimit(internal);
    }

    @Override public boolean isItemValid(int slot, ItemStack stack) {
        int internal = internalSlot(slot);
        return internal >= 0 && state.inventory.isItemValid(internal, stack);
    }

    private static int internalSlot(int slot) {
        if (slot >= 0 && slot < 9) return slot;
        if (slot == 10) return SkilletState.OUTPUT;
        if (slot == 9 || (slot >= 11 && slot < 19)) return SkilletState.remainderSlot(slot == 9 ? 0 : slot - 10);
        return -1;
    }
}
