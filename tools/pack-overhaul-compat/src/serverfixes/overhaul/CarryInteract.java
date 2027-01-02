package serverfixes.overhaul;

import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/** Lets a player who is carrying something still open doors and use waystones. */
public final class CarryInteract {
    private CarryInteract() { }

    /** True when Carry On should leave this click to the block instead of setting its load down. */
    public static boolean useBlock(PlayerInteractEvent.RightClickBlock event) {
        // Sneaking still places against these blocks.
        if (event.getEntity().m_36341_()) return false;
        Block block = event.getLevel().m_8055_(event.getPos()).m_60734_();
        return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock
            || block instanceof ButtonBlock || block instanceof LeverBlock || block instanceof BellBlock
            || block.getClass().getName().startsWith("net.blay09.mods.waystones.block.");
    }
}
