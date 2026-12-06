package serverfixes.overhaul;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.wrapper.SidedInvWrapper;

/** Per-face item handlers for the Villagers Plus ore grinder, which only exposes Forge's unsided wrapper. */
public final class GrinderHoppers {
    private static final int[] SIDE_SLOTS = {1, 3};
    private static final Map<BlockEntity, LazyOptional<IItemHandlerModifiable>[]> HANDLERS =
        Collections.synchronizedMap(new WeakHashMap<>());

    private GrinderHoppers() {
    }

    public static int[] sideSlots(int[] original) {
        return SIDE_SLOTS.clone();
    }

    public static <T> LazyOptional<T> capability(BlockEntity entity, Capability<T> capability, Direction side,
                                                 LazyOptional<T> unsided) {
        if (side == null || capability != ForgeCapabilities.ITEM_HANDLER || entity.m_58901_()
                || !(entity instanceof WorldlyContainer container)) return unsided;
        var handlers = HANDLERS.computeIfAbsent(entity,
            key -> SidedInvWrapper.create(container, Direction.UP, Direction.DOWN, Direction.NORTH));
        return handlers[side == Direction.UP ? 0 : side == Direction.DOWN ? 1 : 2].cast();
    }

    public static void invalidate(BlockEntity entity) {
        var handlers = HANDLERS.remove(entity);
        if (handlers != null) for (var handler : handlers) handler.invalidate();
    }
}
