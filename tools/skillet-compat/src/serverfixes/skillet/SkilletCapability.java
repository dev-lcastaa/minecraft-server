package serverfixes.skillet;

import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity;

final class SkilletCapability implements ICapabilityProvider {
    private final LazyOptional<IItemHandler> itemHandler;

    SkilletCapability(SkilletBlockEntity skillet) {
        itemHandler = LazyOptional.of(() -> new SkilletAutomationHandler(SkilletState.of(skillet)));
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
        return capability == ForgeCapabilities.ITEM_HANDLER ? itemHandler.cast() : LazyOptional.empty();
    }

    void invalidate() {
        itemHandler.invalidate();
    }
}
