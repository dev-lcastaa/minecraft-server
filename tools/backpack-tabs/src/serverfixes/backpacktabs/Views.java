package serverfixes.backpacktabs;

import dev.fallingcloud.betterinventory.inv.PlayerLoadout;
import dev.fallingcloud.betterinventory.logic.TabService;
import dev.fallingcloud.betterinventory.menu.TabStorage;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

/** Swaps a menu's 27 main-inventory slots for a backpack page and back. */
final class Views {
    /** Rows on a page below the 27 slots Better Inventory mirrors from the inventory. */
    static final int PAGE_ROWS = 5;
    static final int SHOWN_ROWS = 3;
    private static final int PAGE_START = 27;

    static final class State {
        /** Menu index of each main-inventory slot, by inventory slot 9-35. */
        final int[] indices = new int[PageView.SIZE];
        final Slot[] originals = new Slot[PageView.SIZE];
        int tab;
        int row;
    }

    private static final Map<AbstractContainerMenu, State> SERVER = new WeakHashMap<>();
    private static final Map<AbstractContainerMenu, State> CLIENT = new WeakHashMap<>();

    private Views() { }

    /** Null when the menu is Better Inventory's own or has no full main inventory to stand in for. */
    static State state(AbstractContainerMenu menu, Player player, boolean client) {
        Map<AbstractContainerMenu, State> states = client ? CLIENT : SERVER;
        State known = states.get(menu);
        if (known != null) return known;
        if (menu.getClass().getName().startsWith("dev.fallingcloud.")) return null;
        State state = new State();
        int found = 0;
        for (int i = 0; i < menu.f_38839_.size(); i++) {
            Slot slot = menu.f_38839_.get(i);
            int main = slot.f_40218_ == player.m_150109_() ? slot.getSlotIndex() - 9 : -1;
            if (main < 0 || main >= PageView.SIZE || state.originals[main] != null) continue;
            state.indices[main] = i;
            state.originals[main] = slot;
            found++;
        }
        if (found != PageView.SIZE) return null;
        states.put(menu, state);
        return state;
    }

    static void showOnServer(ServerPlayer player, int containerId, int tab, int row) {
        AbstractContainerMenu menu = player.f_36096_;
        if (menu.f_38840_ != containerId || !menu.m_6875_(player)) return;
        State state = state(menu, player, false);
        if (state == null) return;
        PlayerLoadout loadout = PlayerLoadout.of(player);
        if (tab != 0 && (!loadout.tabAvailable(tab) || !TabService.switchTo(player, tab))) tab = 0;
        apply(menu, state, loadout, tab, row, tab == 0 ? null : new TabStorage(player, loadout));
        // The client's copy of these slots is unrelated to what is in them now.
        menu.m_150429_();
    }

    static void showOnClient(AbstractContainerMenu menu, Player player, int tab, int row) {
        State state = state(menu, player, true);
        if (state == null) return;
        // The server fills a scratch container; the client never writes the real backpack.
        apply(menu, state, PlayerLoadout.of(player), tab, row, null);
    }

    private static void apply(AbstractContainerMenu menu, State state, PlayerLoadout loadout, int tab, int row,
                              Container storage) {
        state.tab = tab;
        state.row = Math.max(0, Math.min(PAGE_ROWS - SHOWN_ROWS, row));
        int cap = tab == 0 ? 64 : loadout.storageCap();
        PageView view = null;
        if (tab != 0) {
            view = storage == null ? new PageView(new SimpleContainer(PageView.SIZE), 0, cap)
                : new PageView(storage, PAGE_START + state.row * 9, cap);
        }
        for (int i = 0; i < PageView.SIZE; i++) {
            Slot original = state.originals[i];
            Slot slot = original;
            if (view != null) {
                slot = new PageSlot(view, i, original.f_40220_, original.f_40221_, cap);
                slot.f_40219_ = original.f_40219_;
            }
            menu.f_38839_.set(state.indices[i], slot);
        }
    }
}
