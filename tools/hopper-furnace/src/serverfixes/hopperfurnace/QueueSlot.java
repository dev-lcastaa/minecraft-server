package serverfixes.hopperfurnace;

import dev.fallingcloud.betterinventory.menu.BetterInventoryMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import dev.fallingcloud.betterinventory.inv.handler.SlotItemHandler;

/** A waiting queue slot, or the hopper slot that unlocks the queue. */
public final class QueueSlot extends SlotItemHandler {
    private final BetterInventoryMenu menu;
    private final Player player;

    QueueSlot(BetterInventoryMenu menu, Player player, int index, int x, int y) {
        super(menu.loadout.furnace.items, index, x, y);
        this.menu = menu;
        this.player = player;
    }

    private boolean hopperSlot() {
        return getSlotIndex() == Hooks.HOPPER;
    }

    @Override
    public boolean m_6659_() {
        return menu.furnaceOpen() && (hopperSlot() || Hooks.hasHopper(menu.loadout.furnace));
    }

    @Override
    public boolean m_5857_(ItemStack stack) {
        if (!m_6659_()) return false;
        return hopperSlot() ? stack.m_150930_(Items.f_42155_) : Hooks.smeltable(player.m_9236_(), stack);
    }

    @Override
    public int m_6641_() {
        return hopperSlot() ? 1 : super.m_6641_();
    }

    @Override
    public int m_5866_(ItemStack stack) {
        return hopperSlot() ? 1 : super.m_5866_(stack);
    }
}
