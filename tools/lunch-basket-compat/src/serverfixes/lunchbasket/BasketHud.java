package serverfixes.lunchbasket;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.mehvahdjukaar.supplementaries.configs.ClientConfigs;
import net.mehvahdjukaar.supplementaries.reg.ModTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/** Draws the in-hand selection bar for containers above 9 slots as rows of 6, matching the basket GUI. */
public final class BasketHud {
    public static final int COLUMNS = 6;
    private static final int ROW_WIDTH = COLUMNS * 20 + 2;

    private BasketHud() {}

    /** Returns the top of the grid so the selected item's name is drawn above it. */
    public static int render(GuiGraphics graphics, int screenWidth, int screenHeight, int selected, List<ItemStack> items) {
        int rows = (items.size() + COLUMNS - 1) / COLUMNS;
        int centerX = screenWidth / 2;
        int px = ROW_WIDTH / 2 + ClientConfigs.Items.QUIVER_GUI_X.get();
        // Keep the bottom row where Supplementaries draws its single bar.
        int top = screenHeight / 2 - 40 + ClientConfigs.Items.QUIVER_GUI_Y.get() - (rows - 1) * 22;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        PoseStack pose = graphics.m_280168_();
        pose.m_85836_();
        pose.m_252880_(0.0F, 0.0F, -90.0F);
        for (int row = 0; row < rows; row++) {
            int y = top + row * 22;
            graphics.m_280218_(ModTextures.QUIVER_HUD, centerX - px, y, 0, 0, ROW_WIDTH - 1, 22);
            graphics.m_280218_(ModTextures.QUIVER_HUD, centerX + px - 1, y, 0, 0, 1, 22);
        }
        graphics.m_280218_(ModTextures.QUIVER_HUD, centerX - px - 1 + selected % COLUMNS * 20,
            top + selected / COLUMNS * 22 - 1, 24, 22, 24, 24);
        pose.m_85849_();
        var font = Minecraft.m_91087_().f_91062_;
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (stack.m_41619_()) continue;
            int x = centerX - px + 3 + i % COLUMNS * 20;
            int y = top + i / COLUMNS * 22 + 3;
            graphics.m_280256_(stack, x, y, i + 1);
            graphics.m_280370_(font, stack, x, y);
        }
        return top;
    }
}
