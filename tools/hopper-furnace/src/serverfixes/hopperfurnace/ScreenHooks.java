package serverfixes.hopperfurnace;

import dev.fallingcloud.betterinventory.client.screen.BetterInventoryScreen;
import dev.fallingcloud.betterinventory.menu.BetterInventoryMenu;
import java.lang.reflect.Field;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import dev.fallingcloud.betterinventory.inv.handler.SlotItemHandler;

/** Client only: draws the two furnace panels and moves the slots to match. */
public final class ScreenHooks {
    private static final ResourceLocation PLAIN =
        new ResourceLocation("hopper_furnace", "textures/gui/furnace_plain.png");
    private static final ResourceLocation QUEUE =
        new ResourceLocation("hopper_furnace", "textures/gui/furnace_hopper.png");
    private static final int WIDTH = 78;
    private static final int HEIGHT = 130;
    /** The panel sits this far below the screen's top edge. */
    private static final int PANEL_TOP = 37;
    /** Item positions inside each panel, by FurnaceState slot index. */
    private static final int[][] PLAIN_SLOTS = {{30, 12}, {30, 48}, {30, 86}, null, null, null, {5, 108}};
    private static final int[][] QUEUE_SLOTS = {{3, 13}, {30, 46}, {30, 84}, {21, 13}, {39, 13}, {57, 13}, {4, 108}};
    private static final Field SLOT_X = ObfuscationReflectionHelper.findField(Slot.class, "f_40220_");
    private static final Field SLOT_Y = ObfuscationReflectionHelper.findField(Slot.class, "f_40221_");

    private ScreenHooks() { }

    private static boolean hopper(BetterInventoryScreen screen) {
        return Hooks.hasHopper(((BetterInventoryMenu) screen.m_6262_()).loadout.furnace);
    }

    public static void panel(BetterInventoryScreen screen, GuiGraphics graphics, int x, int y) {
        BetterInventoryMenu menu = (BetterInventoryMenu) screen.m_6262_();
        boolean hopper = hopper(screen);
        graphics.m_280163_(hopper ? QUEUE : PLAIN, x, y, 0.0F, 0.0F, WIDTH, HEIGHT, WIDTH, HEIGHT);
        int[][] layout = hopper ? QUEUE_SLOTS : PLAIN_SLOTS;
        for (Slot slot : menu.f_38839_) {
            if (!(slot instanceof SlotItemHandler handled)
                    || handled.getItemHandler() != menu.loadout.furnace.items) continue;
            int[] at = layout[handled.getSlotIndex()];
            if (at == null) continue;
            try {
                SLOT_X.setInt(slot, at[0]);
                SLOT_Y.setInt(slot, PANEL_TOP + at[1]);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Your hopper panel's arrow sits two pixels higher than the stock one. */
    public static int arrowTop(BetterInventoryScreen screen) {
        return hopper(screen) ? 64 : 66;
    }
}
