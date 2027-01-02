package serverfixes.backpacktabs;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.fallingcloud.betterinventory.inv.PlayerLoadout;
import dev.fallingcloud.betterinventory.net.BetterInventoryPayloads;
import dev.fallingcloud.betterinventory.net.Net;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The backpack buttons beside a container screen's inventory rows, its trash slot, and the wheel over its inventory rows. */
@Mod.EventBusSubscriber(modid = "backpack_tabs", value = Dist.CLIENT)
public final class Buttons {
    private static final int SIZE = 12;
    private static final int STEP = 12;
    private static final int UP = -1;
    private static final int DOWN = -2;

    private record Button(int action, int x, int y, String label, String tip, boolean active, boolean enabled) {
        boolean over(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE;
        }
    }

    /** Better Inventory's TrashService targets: the held stack, and taking the last one back. */
    private static final int TRASH_CARRIED = -1;
    private static final int TRASH_RESCUE = -2;
    private static final int TRASH_SIZE = 18;

    /** trashX is negative when no Trash Upgrade is fitted. */
    private record Panel(AbstractContainerScreen<?> screen, Player player, Views.State state, List<Button> buttons,
                         int trashX, int trashY) {
        boolean overTrash(double mouseX, double mouseY) {
            return trashX >= 0 && mouseX >= trashX && mouseX < trashX + TRASH_SIZE
                && mouseY >= trashY && mouseY < trashY + TRASH_SIZE;
        }
    }

    private Buttons() { }

    private static Panel panel(Screen screen) {
        Player player = Minecraft.m_91087_().f_91074_;
        if (player == null || !(screen instanceof AbstractContainerScreen<?> container)
                || screen instanceof CreativeModeInventoryScreen) return null;
        PlayerLoadout loadout = PlayerLoadout.of(player);
        if (loadout.pages() < 1 && !loadout.trashOpen()) return null;
        Views.State state = Views.state(container.m_6262_(), player, true);
        if (state == null) return null;

        Slot first = container.m_6262_().f_38839_.get(state.indices[0]);
        List<Button> buttons = new ArrayList<>();
        if (loadout.pages() >= 1) {
            // A villager's trade list is where the side column would go, so its tabs run along the
            // top of the inventory rows instead. Elsewhere they start level with the rows and stay
            // beside them: wider screens, such as Sophisticated Storage's, have their own panel above.
            boolean across = screen instanceof MerchantScreen;
            int x = container.getGuiLeft() + first.f_40220_ + (across ? -1 : -8 - SIZE - 3);
            int y = container.getGuiTop() + first.f_40221_ - (across ? SIZE + 2 : 1);
            int stepX = across ? STEP : 0;
            int stepY = across ? 0 : STEP;
            buttons.add(new Button(0, x, y, "I", "Your inventory", state.tab == 0, true));
            for (int tab = 1; tab <= loadout.pages(); tab++) {
                buttons.add(new Button(tab, x + tab * stepX, y + tab * stepY, Integer.toString(tab),
                    "Backpack page " + tab, state.tab == tab, loadout.tabAvailable(tab)));
            }
            // The scroll arrows sit apart: after the row of tabs, or in their own column to the left.
            int upX = across ? x + 6 * STEP + 3 : x - SIZE - 1;
            int upY = across ? y : y + STEP;
            buttons.add(new Button(UP, upX, upY, "\u25B2", "Scroll up", false,
                state.tab != 0 && state.row > 0));
            buttons.add(new Button(DOWN, across ? upX + STEP : upX, across ? upY : upY + STEP, "\u25BC",
                "Scroll down", false, state.tab != 0 && state.row < Views.PAGE_ROWS - Views.SHOWN_ROWS));
        }
        // Right of the screen, level with the hotbar.
        int trashX = loadout.trashOpen() ? container.getGuiLeft() + first.f_40220_ + 171 : -1;
        int trashY = container.getGuiTop() + first.f_40221_ + 57;
        return new Panel(container, player, state, buttons, trashX, trashY);
    }

    /** Drawn from textures under textures/gui so that Mindful Darkness darkens them with the screen. */
    private static void sprite(GuiGraphics graphics, String name, int x, int y, int size) {
        graphics.m_280163_(new ResourceLocation("backpack_tabs", "textures/gui/" + name + ".png"),
            x, y, 0.0F, 0.0F, size, size, size, size);
    }

    private static void drawTrash(GuiGraphics graphics, Panel panel, boolean over) {
        ItemStack trashed = PlayerLoadout.of(panel.player).trash.m_8020_(0);
        String name = trashed.m_41619_() ? "trash" : "trash_full";
        sprite(graphics, over ? name + "_hover" : name, panel.trashX, panel.trashY, TRASH_SIZE);
        if (!trashed.m_41619_()) graphics.m_280480_(trashed, panel.trashX + 1, panel.trashY + 1);
    }

    private static void show(Panel panel, int tab, int row) {
        Views.showOnClient(panel.screen.m_6262_(), panel.player, tab, row);
        BackpackTabs.CHANNEL.sendToServer(
            new BackpackTabs.Show(panel.screen.m_6262_().f_38840_, panel.state.tab, panel.state.row));
    }

    @SubscribeEvent
    public static void draw(ScreenEvent.Render.Post event) {
        Panel panel = panel(event.getScreen());
        if (panel == null) return;
        GuiGraphics graphics = event.getGuiGraphics();
        var font = Minecraft.m_91087_().f_91062_;
        RenderSystem.disableDepthTest();
        Button hovered = null;
        for (Button button : panel.buttons) {
            boolean over = button.over(event.getMouseX(), event.getMouseY());
            if (over) hovered = button;
            String face = button.active ? "button_active" : over && button.enabled ? "button_hover" : "button";
            sprite(graphics, face, button.x, button.y, SIZE);
            int ink = button.enabled ? 0xFFFFFFFF : 0xFF555555;
            graphics.m_280056_(font, button.label, button.x + (SIZE - font.m_92895_(button.label) + 1) / 2,
                button.y + 2, ink, false);
        }
        if (panel.trashX >= 0) {
            boolean over = panel.overTrash(event.getMouseX(), event.getMouseY());
            drawTrash(graphics, panel, over);
            if (over && panel.screen.m_6262_().m_142621_().m_41619_()) {
                graphics.m_280557_(font, Component.m_237113_("Trash: destroyed when you close this screen"),
                    event.getMouseX(), event.getMouseY());
            }
        }
        if (hovered != null) {
            graphics.m_280557_(font, Component.m_237113_(hovered.tip), event.getMouseX(), event.getMouseY());
        }
        RenderSystem.enableDepthTest();
    }

    @SubscribeEvent
    public static void click(ScreenEvent.MouseButtonPressed.Pre event) {
        Panel panel = panel(event.getScreen());
        if (panel == null || event.getButton() != 0) return;
        if (panel.overTrash(event.getMouseX(), event.getMouseY())) {
            // Outside the screen's bounds, so this must not fall through and drop the held stack.
            event.setCanceled(true);
            int target = panel.screen.m_6262_().m_142621_().m_41619_() ? TRASH_RESCUE : TRASH_CARRIED;
            Net.sendToServer(new BetterInventoryPayloads.TrashItem(panel.screen.m_6262_().f_38840_, target));
            return;
        }
        for (Button button : panel.buttons) {
            if (!button.over(event.getMouseX(), event.getMouseY())) continue;
            // A click on a greyed button still must not count as "outside" and drop the carried stack.
            event.setCanceled(true);
            if (!button.enabled) return;
            Minecraft.m_91087_().m_91106_().m_120367_(SimpleSoundInstance.m_263171_(SoundEvents.f_12490_, 1.0F));
            if (button.action >= 0) show(panel, button.action, 0);
            else show(panel, panel.state.tab, panel.state.row + (button.action == UP ? -1 : 1));
            return;
        }
    }

    @SubscribeEvent
    public static void scroll(ScreenEvent.MouseScrolled.Pre event) {
        Panel panel = panel(event.getScreen());
        if (panel == null || panel.state.tab == 0) return;
        Slot first = panel.screen.m_6262_().f_38839_.get(panel.state.indices[0]);
        double x = event.getMouseX() - panel.screen.getGuiLeft() - first.f_40220_;
        double y = event.getMouseY() - panel.screen.getGuiTop() - first.f_40221_;
        if (x < -1 || x >= 161 || y < -1 || y >= 53) return;
        event.setCanceled(true);
        show(panel, panel.state.tab, panel.state.row + (event.getScrollDelta() < 0 ? 1 : -1));
    }
}
