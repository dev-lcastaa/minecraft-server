package serverfixes.backpacktabs;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.fallingcloud.betterinventory.inv.PlayerLoadout;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The column of buttons left of a container screen, and the wheel over its inventory rows. */
@Mod.EventBusSubscriber(modid = "backpack_tabs", value = Dist.CLIENT)
public final class Buttons {
    private static final int SIZE = 12;
    private static final int STEP = 13;
    private static final int UP = -1;
    private static final int DOWN = -2;

    private record Button(int action, int x, int y, String label, String tip, boolean active, boolean enabled) {
        boolean over(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE;
        }
    }

    private record Panel(AbstractContainerScreen<?> screen, Player player, Views.State state, List<Button> buttons) { }

    private Buttons() { }

    private static Panel panel(Screen screen) {
        Player player = Minecraft.m_91087_().f_91074_;
        if (player == null || !(screen instanceof AbstractContainerScreen<?> container)
                || screen instanceof CreativeModeInventoryScreen) return null;
        PlayerLoadout loadout = PlayerLoadout.of(player);
        if (loadout.pages() < 1) return null;
        Views.State state = Views.state(container.m_6262_(), player, true);
        if (state == null) return null;

        Slot first = container.m_6262_().f_38839_.get(state.indices[0]);
        int x = container.getGuiLeft() + first.f_40220_ - 8 - SIZE - 3;
        // One column ending level with the bottom of the hotbar.
        int count = loadout.pages() + 3;
        int y = container.getGuiTop() + first.f_40221_ + 75 - count * STEP;
        List<Button> buttons = new ArrayList<>();
        buttons.add(new Button(0, x, y, "I", "Your inventory", state.tab == 0, true));
        for (int tab = 1; tab <= loadout.pages(); tab++) {
            buttons.add(new Button(tab, x, y + tab * STEP, Integer.toString(tab), "Backpack page " + tab,
                state.tab == tab, loadout.tabAvailable(tab)));
        }
        int next = y + (loadout.pages() + 1) * STEP;
        buttons.add(new Button(UP, x, next, "\u25B2", "Scroll up", false, state.tab != 0 && state.row > 0));
        buttons.add(new Button(DOWN, x, next + STEP, "\u25BC", "Scroll down", false,
            state.tab != 0 && state.row < Views.PAGE_ROWS - Views.SHOWN_ROWS));
        return new Panel(container, player, state, buttons);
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
            int face = button.active ? 0xFFFFFFFF : over && button.enabled ? 0xFFDDDDDD : 0xFF8B8B8B;
            graphics.m_280509_(button.x, button.y, button.x + SIZE, button.y + SIZE, 0xFF000000);
            graphics.m_280509_(button.x + 1, button.y + 1, button.x + SIZE - 1, button.y + SIZE - 1, face);
            int ink = !button.enabled ? 0xFF555555 : button.active ? 0xFF000000 : 0xFFFFFFFF;
            graphics.m_280056_(font, button.label, button.x + (SIZE - font.m_92895_(button.label) + 1) / 2,
                button.y + 2, ink, false);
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
