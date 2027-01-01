package serverfixes.backpacktabs;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Three rows of a backpack page, as a 27-slot container. */
final class PageView implements Container {
    static final int SIZE = 27;
    private final Container backing;
    private final int offset;
    private final int stackCap;

    PageView(Container backing, int offset, int stackCap) {
        this.backing = backing;
        this.offset = offset;
        this.stackCap = stackCap;
    }

    @Override public int m_6643_() { return SIZE; }

    @Override public boolean m_7983_() {
        for (int i = 0; i < SIZE; i++) if (!m_8020_(i).m_41619_()) return false;
        return true;
    }

    @Override public ItemStack m_8020_(int slot) { return backing.m_8020_(offset + slot); }

    @Override public ItemStack m_7407_(int slot, int count) { return backing.m_7407_(offset + slot, count); }

    @Override public ItemStack m_8016_(int slot) { return backing.m_8016_(offset + slot); }

    @Override public void m_6836_(int slot, ItemStack stack) { backing.m_6836_(offset + slot, stack); }

    @Override public int m_6893_() { return Math.max(64, stackCap); }

    @Override public void m_6596_() { backing.m_6596_(); }

    @Override public boolean m_6542_(Player player) { return true; }

    @Override public void m_6211_() {
        for (int i = 0; i < SIZE; i++) m_6836_(i, ItemStack.f_41583_);
    }
}
