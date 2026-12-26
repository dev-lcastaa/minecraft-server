package serverfixes.skillet;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

public final class SkilletScreen extends AbstractContainerScreen<SkilletMenu> {
    private static final ResourceLocation TEXTURE =
        new ResourceLocation("skillet_compat", "textures/gui/skillet.png");
    private final SkilletMenu skilletMenu;

    public SkilletScreen(SkilletMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.skilletMenu = menu;
        f_97726_ = 176;
        f_97727_ = 166;
    }

    // AbstractContainerScreen draws neither the dimmed backdrop nor slot tooltips on its own.
    @Override public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        m_280273_(graphics);
        super.m_88315_(graphics, mouseX, mouseY, partialTick);
        m_280072_(graphics, mouseX, mouseY);
    }

    @Override protected void m_280003_(GuiGraphics graphics, int mouseX, int mouseY) {
        // The skillet panel intentionally draws neither container label.
    }

    @Override protected void m_7286_(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.m_280218_(TEXTURE, getGuiLeft(), getGuiTop(), 0, 0, f_97726_, f_97727_);
        int progress = skilletMenu.getCookProgress(24);
        if (progress > 0) {
            graphics.m_280218_(TEXTURE, getGuiLeft() + 89, getGuiTop() + 26, 176, 15, progress, 16);
        }
        if (skilletMenu.isHeated()) {
            graphics.m_280218_(TEXTURE, getGuiLeft() + 48, getGuiTop() + 65, 176, 0, 17, 15);
        }
    }
}
