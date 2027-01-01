package serverfixes.backpacktabs;

import dev.fallingcloud.betterinventory.inv.BigStackHandler;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Stands where a main-inventory slot was while a backpack page is shown. */
final class PageSlot extends Slot {
    private final int stackCap;

    PageSlot(PageView view, int slot, int x, int y, int stackCap) {
        super(view, slot, x, y);
        this.stackCap = stackCap;
    }

    @Override public int m_6641_() { return Math.max(64, stackCap); }

    @Override public int m_5866_(ItemStack stack) { return BigStackHandler.capFor(stack, stackCap); }
}
