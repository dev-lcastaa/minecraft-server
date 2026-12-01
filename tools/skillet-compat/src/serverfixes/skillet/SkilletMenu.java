package serverfixes.skillet;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.SlotItemHandler;
import vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity;

public final class SkilletMenu extends AbstractContainerMenu {
    private final SkilletBlockEntity skillet;
    private final SkilletState state;
    private final int[] clientData = new int[3];
    private final ContainerData data = new ContainerData() {
        @Override public int m_6413_(int index) {
            if (index < 0 || index >= clientData.length) throw new IndexOutOfBoundsException(index);
            if (skillet.m_58904_() != null && !skillet.m_58904_().m_5776_()) {
                return switch (index) {
                    case 0 -> state.cookTime;
                    case 1 -> state.cookTimeTotal;
                    case 2 -> skillet.isHeated() ? 1 : 0;
                    default -> throw new IndexOutOfBoundsException(index);
                };
            }
            return clientData[index];
        }

        @Override public void m_8050_(int index, int value) {
            if (index < 0 || index >= clientData.length) throw new IndexOutOfBoundsException(index);
            clientData[index] = value;
        }

        @Override public int m_6499_() { return clientData.length; }
    };

    public SkilletMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buffer) {
        this(containerId, playerInventory, getSkillet(playerInventory, buffer.m_130135_()));
    }

    public SkilletMenu(int containerId, Inventory playerInventory, SkilletBlockEntity skillet) {
        super(SkilletCompat.SKILLET_MENU.get(), containerId);
        this.skillet = skillet;
        this.state = SkilletState.of(skillet);
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                m_38897_(new SlotItemHandler(state.inventory, row * 3 + column, 30 + column * 18, 11 + row * 18));
            }
        }
        m_38897_(new OutputSlot(state, 124, 27));
        if (state.inventory.getStackInSlot(SkilletState.OUTPUT).m_41619_()) {
            state.returnContainers(playerInventory.f_35978_);
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                m_38897_(new Slot(playerInventory, column + row * 9 + 9, 8 + column * 18, 84 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            m_38897_(new Slot(playerInventory, column, 8 + column * 18, 142));
        }
        m_38884_(data);
    }

    int getCookProgress(int pixels) {
        int total = data.m_6413_(1);
        return total <= 0 ? 0 : Math.min(pixels, data.m_6413_(0) * pixels / total);
    }

    boolean isHeated() {
        return data.m_6413_(2) != 0;
    }

    private static SkilletBlockEntity getSkillet(Inventory inventory, BlockPos pos) {
        if (inventory.f_35978_.m_9236_().m_7702_(pos) instanceof SkilletBlockEntity skillet) return skillet;
        throw new IllegalStateException("Skillet menu opened without a Farmer's Delight skillet at " + pos);
    }

    @Override public boolean m_6875_(Player player) {
        BlockPos pos = skillet.m_58899_();
        return player.m_9236_() == skillet.m_58904_()
            && player.m_20275_(pos.m_123341_() + 0.5D, pos.m_123342_() + 0.5D, pos.m_123343_() + 0.5D) <= 64.0D;
    }

    @Override public ItemStack m_7648_(Player player, int index) {
        ItemStack empty = ItemStack.f_41583_;
        Slot slot = f_38839_.get(index);
        if (slot == null || !slot.m_6657_()) return empty;
        ItemStack source = slot.m_7993_();
        ItemStack copy = source.m_41777_();
        if (index < 10) {
            if (!moveItemStackTo(source, 10, f_38839_.size(), true)) return empty;
        } else if (!moveItemStackTo(source, 0, 9, false)) {
            return empty;
        }
        if (source.m_41619_()) slot.m_5852_(ItemStack.f_41583_);
        else slot.m_6654_();
        slot.m_142406_(player, source);
        return copy;
    }

    private boolean moveItemStackTo(ItemStack stack, int start, int end, boolean reverse) {
        return m_38903_(stack, start, end, reverse);
    }

    private static final class OutputSlot extends SlotItemHandler {
        private final SkilletState state;

        OutputSlot(SkilletState state, int x, int y) {
            super(state.inventory, SkilletState.OUTPUT, x, y);
            this.state = state;
        }

        @Override public boolean m_5857_(ItemStack stack) { return false; }
        @Override public void m_142406_(Player player, ItemStack stack) {
            super.m_142406_(player, stack);
            state.returnContainers(player);
        }
    }
}
