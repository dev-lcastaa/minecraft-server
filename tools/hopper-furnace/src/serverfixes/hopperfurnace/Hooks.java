package serverfixes.hopperfurnace;

import dev.fallingcloud.betterinventory.inv.BigStackHandler;
import dev.fallingcloud.betterinventory.inv.ComponentBackedHandler;
import dev.fallingcloud.betterinventory.inv.FurnaceState;
import dev.fallingcloud.betterinventory.inv.PlayerLoadout;
import dev.fallingcloud.betterinventory.inv.handler.ItemStackHandler;
import dev.fallingcloud.betterinventory.logic.FurnaceService;
import dev.fallingcloud.betterinventory.menu.BetterInventoryMenu;
import dev.fallingcloud.betterinventory.registry.ModComponents;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import dev.fallingcloud.betterinventory.inv.handler.SlotItemHandler;

/** The furnace attachment's hopper queue. Slot numbers are FurnaceState.items indices. */
public final class Hooks {
    public static final int INPUT = 0;
    public static final int FUEL = 1;
    public static final int OUTPUT = 2;
    public static final int HOPPER = 6;
    public static final int SIZE = 7;
    /** Queue order: the input slot is the head, then three waiting slots. */
    public static final int[] QUEUE = {INPUT, 3, 4, 5};
    private static final int BACKPACK_SLOTS = 360;
    private static final int PAGE_SLOTS = 72;
    /** Menu slots 0-80 are the hotbar, main inventory and gathered storage. */
    private static final int CARRIED_END = 81;

    private Hooks() { }

    public static boolean hasHopper(FurnaceState furnace) {
        return furnace.items.getStackInSlot(HOPPER).m_150930_(Items.f_42155_);
    }

    /** Old saves hold three slots; ItemStackHandler.setSize alone would empty them. */
    public static void grow(ItemStackHandler items, int size) {
        List<ItemStack> kept = new ArrayList<>();
        for (int i = 0; i < items.getSlots(); i++) kept.add(items.getStackInSlot(i));
        items.setSize(size);
        for (int i = 0; i < Math.min(size, kept.size()); i++) items.setStackInSlot(i, kept.get(i));
    }

    static boolean smeltable(Level level, ItemStack stack) {
        return !stack.m_41619_() && FurnaceService.smelting(level, stack) != null;
    }

    /** Runs before the mod's own furnace tick. */
    public static void tick(ServerPlayer player, PlayerLoadout loadout) {
        if (!loadout.hasFurnace()) return;
        FurnaceState furnace = loadout.furnace;
        ItemStackHandler items = furnace.items;
        if (!hasHopper(furnace)) {
            // Without a hopper there is no queue: hand anything still waiting back.
            for (int i = 1; i < QUEUE.length; i++) giveBack(player, items, QUEUE[i]);
            return;
        }
        ItemStack head = items.getStackInSlot(INPUT);
        if (!head.m_41619_() && !smeltable(player.m_9236_(), head) && waiting(items)) giveBack(player, items, INPUT);
        advance(furnace);
        collect(player, loadout);
    }

    private static boolean waiting(ItemStackHandler items) {
        for (int i = 1; i < QUEUE.length; i++) if (!items.getStackInSlot(QUEUE[i]).m_41619_()) return true;
        return false;
    }

    /** Closes gaps so the next queued stack is the one being smelted. */
    static void advance(FurnaceState furnace) {
        ItemStackHandler items = furnace.items;
        int write = 0;
        for (int read = 0; read < QUEUE.length; read++) {
            ItemStack stack = items.getStackInSlot(QUEUE[read]);
            if (stack.m_41619_()) continue;
            if (read != write) {
                items.setStackInSlot(QUEUE[write], stack);
                items.setStackInSlot(QUEUE[read], ItemStack.f_41583_);
                if (write == 0) furnace.cook = 0;
            }
            write++;
        }
    }

    /** Finished items go to the inventory, then the backpack; the rest waits in the output. */
    private static void collect(ServerPlayer player, PlayerLoadout loadout) {
        ItemStackHandler items = loadout.furnace.items;
        ItemStack output = items.getStackInSlot(OUTPUT);
        if (output.m_41619_()) return;
        ItemStack rest = output.m_41777_();
        player.m_150109_().m_36054_(rest);
        if (!rest.m_41619_()) rest = stow(loadout, rest);
        if (rest.m_41613_() == output.m_41613_()) return;
        items.setStackInSlot(OUTPUT, rest.m_41619_() ? ItemStack.f_41583_ : rest);
        FurnaceService.popExperience(player, loadout.furnace);
    }

    private static ItemStack stow(PlayerLoadout loadout, ItemStack stack) {
        BigStackHandler store;
        if (loadout.packFree) {
            store = loadout.heldPages;
        } else {
            if (loadout.backpack().m_41619_()) return stack;
            store = new ComponentBackedHandler(loadout.backpack(), ModComponents.BACKPACK_CONTENTS,
                BACKPACK_SLOTS, loadout::storageCap);
        }
        int slots = Math.min(store.getSlots(), loadout.pages() * PAGE_SLOTS);
        // Top up matching stacks before opening empty slots.
        for (boolean empty : new boolean[] {false, true}) {
            for (int i = 0; i < slots && !stack.m_41619_(); i++) {
                if (store.getStackInSlot(i).m_41619_() == empty) stack = store.insertItem(i, stack, false);
            }
        }
        return stack;
    }

    private static void giveBack(ServerPlayer player, ItemStackHandler items, int slot) {
        ItemStack stack = items.getStackInSlot(slot);
        if (stack.m_41619_()) return;
        items.setStackInSlot(slot, ItemStack.f_41583_);
        player.m_150109_().m_150079_(stack);
    }

    /** Shift-click. Returns null to leave the click to Better Inventory. */
    public static ItemStack quickMove(BetterInventoryMenu menu, Player player, int index) {
        if (!menu.furnaceOpen() || index < 0 || index >= menu.f_38839_.size()) return null;
        Slot slot = menu.f_38839_.get(index);
        if (!slot.m_6657_()) return null;
        FurnaceState furnace = menu.loadout.furnace;
        ItemStack stack = slot.m_7993_();
        if (slot instanceof QueueSlot) {
            ItemStack rest = stack.m_41777_();
            player.m_150109_().m_36054_(rest);
            slot.m_5852_(rest.m_41619_() ? ItemStack.f_41583_ : rest);
            return ItemStack.f_41583_;
        }
        if (index >= CARRIED_END) return null;
        ItemStackHandler items = furnace.items;
        if (stack.m_150930_(Items.f_42155_) && items.getStackInSlot(HOPPER).m_41619_()) {
            ItemStack one = stack.m_41777_();
            one.m_41764_(1);
            items.setStackInSlot(HOPPER, one);
            ItemStack left = stack.m_41777_();
            left.m_41774_(1);
            slot.m_5852_(left.m_41619_() ? ItemStack.f_41583_ : left);
            return ItemStack.f_41583_;
        }
        if (!hasHopper(furnace) || !smeltable(player.m_9236_(), stack)) return null;
        // Logs and the like are fuel too: fill an empty fuel slot the usual way first.
        if (FurnaceService.isFuel(stack) && items.getStackInSlot(FUEL).m_41619_()) return null;
        ItemStack rest = stack.m_41777_();
        for (boolean empty : new boolean[] {false, true}) {
            for (int queued : QUEUE) {
                if (rest.m_41619_()) break;
                if (items.getStackInSlot(queued).m_41619_() == empty) rest = items.insertItem(queued, rest, false);
            }
        }
        if (rest.m_41613_() == stack.m_41613_()) return null;
        slot.m_5852_(rest.m_41619_() ? ItemStack.f_41583_ : rest);
        return ItemStack.f_41583_;
    }

    /** Called at the end of the menu's constructor: queue slots and the hopper slot. */
    public static Slot[] extraSlots(BetterInventoryMenu menu, Player player) {
        // Positions are for the screen only; ScreenHooks moves them with the layout.
        return new Slot[] {new QueueSlot(menu, player, 3, 21, 50), new QueueSlot(menu, player, 4, 39, 50),
            new QueueSlot(menu, player, 5, 57, 50), new QueueSlot(menu, player, HOPPER, 5, 145)};
    }
}
