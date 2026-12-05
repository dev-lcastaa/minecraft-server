package serverfixes.overhaul;

import com.google.common.collect.Ordering;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.extensions.common.IClientMobEffectExtensions;

/**
 * Replaces the survival inventory's effect boxes, which EMI and vanilla squeeze until they overlap, with
 * 24-pixel icons stacked in columns beside the panel. Nothing is drawn above the panel, so tabs other mods
 * place over its top-right corner stay clear, and {@link EffectGridEmiPlugin} keeps EMI's sidebars off it.
 */
public final class EffectGrid {
    static final String EMI_CONFIG = "dev.emi.emi.config.EmiConfig";
    static final String EMI_LOCATION = "dev.emi.emi.config.EffectLocation";
    static final int TILE = 24;
    static final int STEP = TILE + 1;
    static final int GAP = 2;
    static final int MAX_COLUMNS = 3;
    private static Field emiLocation;
    private static Object emiHidden;
    private static boolean emiMissing;
    private static Object savedLocation;

    private EffectGrid() {
    }

    static boolean applies(Object screen) {
        return screen != null && screen.getClass() == InventoryScreen.class;
    }

    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (applies(event.getScreen())) hideEmi();
    }

    // EMI's top boxes stay hidden for as long as the inventory is open, so its own exclusion area doesn't
    // flip between frames; any other screen gets the user's configured location back.
    public static void onRenderPre(ScreenEvent.Render.Pre event) {
        if (applies(event.getScreen())) hideEmi();
        else restoreEmi();
    }

    public static void onScreenClosing(ScreenEvent.Closing event) {
        if (applies(event.getScreen())) restoreEmi();
    }

    public static void onVanillaEffects(ScreenEvent.RenderInventoryMobEffects event) {
        if (applies(event.getScreen()) && event.isCancelable()) event.setCanceled(true);
    }

    public static void onRenderPost(ScreenEvent.Render.Post event) {
        if (!applies(event.getScreen())) return;
        draw((InventoryScreen) event.getScreen(), event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
    }

    private static boolean findEmi() {
        if (emiMissing) return false;
        if (emiLocation != null) return true;
        try {
            emiLocation = Class.forName(EMI_CONFIG).getField("effectLocation");
            emiHidden = Enum.valueOf(Class.forName(EMI_LOCATION).asSubclass(Enum.class), "HIDDEN");
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            emiMissing = true;
            return false;
        }
    }

    private static void hideEmi() {
        if (!findEmi()) return;
        try {
            Object current = emiLocation.get(null);
            if (current != emiHidden) savedLocation = current;
            emiLocation.set(null, emiHidden);
        } catch (IllegalAccessException error) {
            emiMissing = true;
        }
    }

    private static void restoreEmi() {
        if (savedLocation == null || emiLocation == null) return;
        try {
            emiLocation.set(null, savedLocation);
        } catch (IllegalAccessException ignored) {
        }
        savedLocation = null;
    }

    /**
     * Every tile origin (x, y) beside the panel, in fill order: top-down columns on the right of the panel,
     * or on the left when the screen has no room on the right. Never above the panel's top edge.
     */
    static int[][] slots(int left, int top, int width, int height, int screenWidth) {
        int rows = Math.max(1, height / STEP);
        int start = left + width + GAP;
        int columns = Math.min(MAX_COLUMNS, (screenWidth - start + 1) / STEP);
        boolean right = columns > 0;
        if (!right) columns = Math.max(1, Math.min(MAX_COLUMNS, (left - GAP + 1) / STEP));
        int[][] cells = new int[rows * columns][];
        for (int i = 0; i < cells.length; i++) {
            int column = i / rows;
            int x = right ? start + column * STEP : left - GAP - TILE - column * STEP;
            cells[i] = new int[] {x, top + i % rows * STEP};
        }
        return cells;
    }

    static List<MobEffectInstance> visibleEffects() {
        Minecraft minecraft = Minecraft.m_91087_();
        if (minecraft.f_91074_ == null) return List.of();
        List<MobEffectInstance> effects = Ordering.natural().sortedCopy(minecraft.f_91074_.m_21220_());
        effects.removeIf(effect -> !IClientMobEffectExtensions.of(effect).isVisibleInInventory(effect));
        return effects;
    }

    static int[][] cells(InventoryScreen screen, int count) {
        int[][] slots = slots(screen.getGuiLeft(), screen.getGuiTop(), screen.getXSize(), screen.getYSize(),
            screen.f_96543_);
        return Arrays.copyOf(slots, Math.min(count, slots.length));
    }

    private static void draw(InventoryScreen screen, GuiGraphics graphics, int mouseX, int mouseY) {
        Minecraft minecraft = Minecraft.m_91087_();
        List<MobEffectInstance> effects = visibleEffects();
        if (effects.isEmpty()) return;
        int[][] cells = cells(screen, effects.size());
        int shown = effects.size() > cells.length ? cells.length - 1 : effects.size();
        Font font = minecraft.f_91062_;
        MobEffectInstance hovered = null;
        for (int i = 0; i < shown; i++) {
            MobEffectInstance effect = effects.get(i);
            int x = cells[i][0];
            int y = cells[i][1];
            tile(graphics, x, y, border(effect));
            graphics.m_280159_(x + 3, y + 3, 0, 18, 18, minecraft.m_91306_().m_118732_(effect.m_19544_()));
            if (effect.m_19564_() > 0) {
                String level = String.valueOf(effect.m_19564_() + 1);
                graphics.m_280056_(font, level, x + TILE - 1 - font.m_92895_(level), y + TILE - 9, 0xFFFFFF, true);
            }
            if (inside(mouseX, mouseY, x, y)) hovered = effect;
        }
        if (shown < effects.size()) {
            int x = cells[shown][0];
            int y = cells[shown][1];
            tile(graphics, x, y, 0xFF8B8B8B);
            String more = "+" + (effects.size() - shown);
            graphics.m_280056_(font, more, x + (TILE - font.m_92895_(more)) / 2, y + 8, 0xFFFFFF, true);
            if (inside(mouseX, mouseY, x, y)) {
                graphics.m_280666_(font, effects.subList(shown, effects.size()).stream()
                    .map(EffectGrid::title).map(Component.class::cast).toList(), mouseX, mouseY);
            }
        }
        if (hovered != null) {
            graphics.m_280666_(font, List.of(title(hovered),
                MobEffectUtil.m_267641_(hovered, 1.0F).m_6881_().m_130940_(ChatFormatting.GRAY)), mouseX, mouseY);
        }
    }

    private static boolean inside(int mouseX, int mouseY, int x, int y) {
        return mouseX >= x && mouseX < x + TILE && mouseY >= y && mouseY < y + TILE;
    }

    private static void tile(GuiGraphics graphics, int x, int y, int border) {
        graphics.m_280509_(x, y, x + TILE, y + TILE, 0xFF000000);
        graphics.m_280509_(x + 1, y + 1, x + TILE - 1, y + TILE - 1, border);
        graphics.m_280509_(x + 2, y + 2, x + TILE - 2, y + TILE - 2, 0xFF373737);
    }

    private static int border(MobEffectInstance effect) {
        MobEffectCategory category = effect.m_19544_().m_19483_();
        if (category == MobEffectCategory.HARMFUL) return 0xFFB03A3A;
        if (category == MobEffectCategory.BENEFICIAL) return 0xFF4E9A4E;
        return 0xFF8B8B8B;
    }

    private static MutableComponent title(MobEffectInstance effect) {
        MutableComponent name = effect.m_19544_().m_19482_().m_6881_();
        if (effect.m_19564_() > 0) {
            name.m_130946_(" ").m_7220_(Component.m_237115_("enchantment.level." + (effect.m_19564_() + 1)));
        }
        return name;
    }
}
