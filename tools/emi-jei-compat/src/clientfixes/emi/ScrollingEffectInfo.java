package clientfixes.emi;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.Widget;
import dev.emi.emi.api.widget.WidgetHolder;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraftforge.client.event.ScreenEvent;

/** EMIffect's status effect page with the description limited to {@link #VISIBLE} lines and a scroll bar. */
public final class ScrollingEffectInfo implements EmiRecipe {
    static final int VISIBLE = 12;
    static final int LINE = 9;
    static final int TEXT_X = 31;
    static final int TEXT_Y = 14;
    static final int FULL_WIDTH = 110;
    static final int BAR_WIDTH = 3;
    // Narrower than EMIffect's 110 px so the scroll bar fits inside the page.
    static final int TEXT_WIDTH = FULL_WIDTH - BAR_WIDTH - 3;
    private static Description hovered;
    private static long hoveredAt;

    private final EmiRecipe original;
    private final MobEffect effect;
    private final List<FormattedCharSequence> lines;
    private final int inputRows;

    ScrollingEffectInfo(EmiRecipe original, MobEffect effect, List<FormattedCharSequence> lines) {
        this.original = original;
        this.effect = effect;
        this.lines = lines;
        this.inputRows = (original.getInputs().size() + 5) / 6;
    }

    @Override
    public EmiRecipeCategory getCategory() {
        return original.getCategory();
    }

    @Override
    public ResourceLocation getId() {
        return original.getId();
    }

    @Override
    public List<EmiIngredient> getInputs() {
        return original.getInputs();
    }

    @Override
    public List<EmiStack> getOutputs() {
        return original.getOutputs();
    }

    @Override
    public int getDisplayWidth() {
        return original.getDisplayWidth();
    }

    static int textHeight() {
        return Math.max(VISIBLE * LINE, 30);
    }

    @Override
    public int getDisplayHeight() {
        return TEXT_Y + textHeight() + 4 + inputRows * 18 + 2;
    }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        Font font = Minecraft.m_91087_().f_91062_;
        EmiStack stack = original.getOutputs().get(0);
        FormattedCharSequence name = stack.getName().m_7532_();
        widgets.addText(name, TEXT_X + (113 - font.m_92724_(name)) / 2, 2, color(effect.m_19483_()), true);
        widgets.add(new Description(lines));
        int top = textHeight() + 12;
        List<EmiIngredient> inputs = original.getInputs();
        for (int i = 0; i < inputs.size(); i++) {
            widgets.addSlot(inputs.get(i), 18 + i % 6 * 18, top + 4 + i / 6 * 18);
        }
        widgets.add(new SlotWidget(stack, 3, (top - 26) / 2).large(true));
    }

    static int color(MobEffectCategory category) {
        ChatFormatting format = switch (category) {
            case BENEFICIAL -> ChatFormatting.GREEN;
            case NEUTRAL -> ChatFormatting.GOLD;
            case HARMFUL -> ChatFormatting.RED;
        };
        return format.m_126665_();
    }

    /** Largest first line that still fills the window. */
    static int maxOffset(int total) {
        return Math.max(0, total - VISIBLE);
    }

    static int clamp(int offset, int total) {
        return Math.max(0, Math.min(maxOffset(total), offset));
    }

    /** Scroll thumb as {top, height} within a track of {@code track} pixels. */
    static int[] thumb(int offset, int total, int track) {
        if (total <= VISIBLE) return new int[] {0, track};
        int height = Math.max(8, track * VISIBLE / total);
        return new int[] {(track - height) * offset / maxOffset(total), height};
    }

    public static void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        Description target = hovered;
        if (target == null || Util.m_137550_() - hoveredAt > 100 || event.getScrollDelta() == 0) return;
        target.scroll(event.getScrollDelta() > 0 ? -1 : 1);
        event.setCanceled(true);
    }

    static final class Description extends Widget {
        private final List<FormattedCharSequence> lines;
        private int offset;

        Description(List<FormattedCharSequence> lines) {
            this.lines = lines;
        }

        private int barX() {
            return TEXT_X + FULL_WIDTH - BAR_WIDTH;
        }

        void scroll(int amount) {
            offset = clamp(offset + amount, lines.size());
        }

        @Override
        public Bounds getBounds() {
            return new Bounds(TEXT_X, TEXT_Y, FULL_WIDTH, VISIBLE * LINE);
        }

        @Override
        public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            Font font = Minecraft.m_91087_().f_91062_;
            int end = Math.min(lines.size(), offset + VISIBLE);
            for (int i = offset; i < end; i++) {
                graphics.m_280649_(font, lines.get(i), TEXT_X, TEXT_Y + (i - offset) * LINE, 0xFFFFFF, true);
            }
            int track = VISIBLE * LINE;
            int[] thumb = thumb(offset, lines.size(), track);
            graphics.m_280509_(barX(), TEXT_Y, barX() + BAR_WIDTH, TEXT_Y + track, 0xFF1E1E1E);
            graphics.m_280509_(barX(), TEXT_Y + thumb[0], barX() + BAR_WIDTH, TEXT_Y + thumb[0] + thumb[1], 0xFFA0A0A0);
            if (getBounds().contains(mouseX, mouseY)) {
                hovered = this;
                hoveredAt = Util.m_137550_();
            }
        }

        @Override
        public boolean mouseClicked(int mouseX, int mouseY, int button) {
            if (button != 0 || mouseX < barX() - 2) return false;
            int[] thumb = thumb(offset, lines.size(), VISIBLE * LINE);
            int y = mouseY - TEXT_Y;
            if (y < thumb[0]) scroll(-(VISIBLE - 1));
            else if (y >= thumb[0] + thumb[1]) scroll(VISIBLE - 1);
            return true;
        }
    }
}
