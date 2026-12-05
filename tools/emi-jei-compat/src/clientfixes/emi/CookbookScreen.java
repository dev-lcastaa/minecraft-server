package clientfixes.emi;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import com.mojang.datafixers.util.Pair;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraftforge.registries.ForgeRegistries;
import vectorwing.farmersdelight.common.block.FeastBlock;
import vectorwing.farmersdelight.common.block.PieBlock;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The Ultimate Cookbook: every Delight-family food and drink with a recipe, browsable by tier.
 * Entries are discovered from the registries and EMI each time the book opens, so newly added
 * delight mods appear automatically. It is a container screen so EMI's Back button returns here.
 * The Dog Food tab lists the dog-safe foods (serverfixes:dog_food) and what each gives a dog.
 */
public final class CookbookScreen extends AbstractContainerScreen<AbstractContainerMenu> {
    private static final ResourceLocation TEXTURE = new ResourceLocation("emi_jei_compat", "textures/gui/cookbook.png");
    private static final String[] TABS = {"tier_1", "tier_2", "tier_3", "tier_4", "drinks", "monster_foods", "dog_food", "unsorted"};
    private static final int TAB_HEIGHT = 22, BOOK_HEIGHT = 163, COLUMNS = 6, ROWS = 5, CELL = 18;
    private static final int PER_PAGE = COLUMNS * ROWS, PER_SPREAD = PER_PAGE * 2;
    private static final int[] PAGE_X = {12, 136};
    private static final int GRID_Y = 33, TEXT = 0xFF3F2A14;
    private static final TagKey<Item> FD_DRINKS = tag("farmersdelight", "drinks");
    private static final TagKey<Item> EXCLUDED = tag("skillet_compat", "cookbook/excluded");
    private static final TagKey<Item> DOG_FOOD = tag("serverfixes", "dog_food");
    private static final int DOG_TAB = 6, UNSORTED_TAB = 7;
    // Matches serverfixes.overhaul.DogFood: one food point is five dog hunger points.
    private static final int DOG_HUNGER_PER_FOOD = 5;

    private static int lastTab;

    private final List<List<ItemStack>> tabs = new ArrayList<>();
    private final List<ItemStack> all = new ArrayList<>();
    private List<ItemStack> shown = List.of();
    private EditBox search;
    private int tab, spread;

    public static void open() {
        Minecraft minecraft = Minecraft.m_91087_();
        if (minecraft.f_91074_ == null) return;
        minecraft.m_91152_(new CookbookScreen(minecraft.f_91074_));
    }

    private CookbookScreen(Player player) {
        super(new AbstractContainerMenu(null, -1) {
            @Override public ItemStack m_7648_(Player p, int index) { return ItemStack.f_41583_; }
            @Override public boolean m_6875_(Player p) { return true; }
        }, player.m_150109_(), Component.m_237115_("item.skillet_compat.ultimate_cookbook"));
        f_97726_ = 256;
        f_97727_ = TAB_HEIGHT + BOOK_HEIGHT;
        collectEntries();
        tab = Math.min(lastTab, TABS.length - 1);
        if (tabs.get(tab).isEmpty()) tab = firstNonEmptyTab();
    }

    private static TagKey<Item> tag(String namespace, String path) {
        return TagKey.m_203882_(Registries.f_256913_, new ResourceLocation(namespace, path));
    }

    static boolean delightNamespace(String namespace) {
        return namespace.contains("delight") || namespace.contains("respite") || namespace.equals("kubejs");
    }

    private static boolean isDish(ItemStack stack) {
        if (stack.m_41614_() || stack.m_41780_() == UseAnim.DRINK || stack.m_204117_(FD_DRINKS)) return true;
        for (int i = 0; i < 6; i++) if (stack.m_204117_(tabTag(i))) return true;
        if (stack.m_41720_() instanceof BlockItem blockItem) {
            Block block = blockItem.m_40614_();
            return block instanceof FeastBlock || block instanceof PieBlock || block instanceof CakeBlock;
        }
        return false;
    }

    private static TagKey<Item> tabTag(int index) {
        return tag("skillet_compat", "cookbook/" + TABS[index]);
    }

    private static boolean hasRecipe(ItemStack stack) {
        for (EmiRecipe recipe : EmiApi.getRecipeManager().getRecipesByOutput(EmiStack.of(stack))) {
            if (!recipe.getCategory().getId().m_135827_().equals("emi")) return true;
        }
        return false;
    }

    private static int tabOf(ItemStack stack) {
        if (stack.m_204117_(tabTag(4)) || stack.m_41780_() == UseAnim.DRINK || stack.m_204117_(FD_DRINKS)) return 4;
        if (stack.m_204117_(tabTag(5))) return 5;
        for (int i = 0; i < 4; i++) if (stack.m_204117_(tabTag(i))) return i;
        return UNSORTED_TAB;
    }

    private void collectEntries() {
        for (int i = 0; i < TABS.length; i++) tabs.add(new ArrayList<>());
        for (Item item : ForgeRegistries.ITEMS.getValues()) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
            if (id == null) continue;
            ItemStack stack = new ItemStack(item);
            boolean dogFood = stack.m_204117_(DOG_FOOD) && item.m_41473_() != null;
            if (dogFood) tabs.get(DOG_TAB).add(stack);
            if (delightNamespace(id.m_135827_()) && !stack.m_204117_(EXCLUDED) && isDish(stack) && hasRecipe(stack)) {
                tabs.get(tabOf(stack)).add(stack);
                all.add(stack);
            } else if (dogFood) {
                all.add(stack);
            }
        }
        Comparator<ItemStack> byName = Comparator.comparing(s -> s.m_41786_().getString());
        tabs.forEach(list -> list.sort(byName));
        all.sort(byName);
    }

    private int firstNonEmptyTab() {
        for (int i = 0; i < TABS.length; i++) if (!tabs.get(i).isEmpty()) return i;
        return 0;
    }

    private List<Integer> visibleTabs() {
        List<Integer> visible = new ArrayList<>();
        for (int i = 0; i < TABS.length; i++) if (i != UNSORTED_TAB || !tabs.get(i).isEmpty()) visible.add(i);
        return visible;
    }

    private void refresh() {
        String query = search == null ? "" : search.m_94155_().trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) {
            shown = tabs.get(tab);
        } else {
            List<ItemStack> matches = new ArrayList<>();
            for (ItemStack stack : all) {
                if (stack.m_41786_().getString().toLowerCase(Locale.ROOT).contains(query)
                        || String.valueOf(ForgeRegistries.ITEMS.getKey(stack.m_41720_())).contains(query)) {
                    matches.add(stack);
                }
            }
            shown = matches;
        }
        spread = Math.min(spread, spreads() - 1);
    }

    private int spreads() {
        return Math.max(1, (shown.size() + PER_SPREAD - 1) / PER_SPREAD);
    }

    private boolean searching() {
        return search != null && !search.m_94155_().isBlank();
    }

    @Override
    protected void m_7856_() {
        super.m_7856_();
        String previous = search == null ? "" : search.m_94155_();
        search = new EditBox(f_96547_, f_97735_ + 138, f_97736_ + TAB_HEIGHT + 14, 70, 10,
            Component.m_237115_("emi_jei_compat.cookbook.search"));
        search.m_94182_(false);
        search.m_94199_(50);
        search.m_94202_(0xFFF2E6C8);
        search.m_257771_(Component.m_237115_("emi_jei_compat.cookbook.search"));
        search.m_94144_(previous);
        search.m_94151_(value -> { spread = 0; refresh(); });
        m_142416_(search);
        refresh();
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        m_280273_(graphics);
        super.m_88315_(graphics, mouseX, mouseY, partialTick);
        ItemStack hovered = stackAt(mouseX, mouseY);
        if (!hovered.m_41619_()) {
            if (tab == DOG_TAB && !searching()) {
                List<Component> lines = new ArrayList<>(Screen.m_280152_(Minecraft.m_91087_(), hovered));
                lines.addAll(dogFoodLines(hovered));
                graphics.renderTooltip(f_96547_, lines, hovered.m_150921_(), hovered, mouseX, mouseY);
            } else {
                graphics.m_280153_(f_96547_, hovered, mouseX, mouseY);
            }
            return;
        }
        int hoveredTab = tabAt(mouseX, mouseY);
        if (hoveredTab >= 0) {
            graphics.m_280557_(f_96547_, Component.m_237110_("emi_jei_compat.cookbook.tab_tooltip",
                tabName(hoveredTab), tabs.get(hoveredTab).size()), mouseX, mouseY);
        }
    }

    @Override
    protected void m_7286_(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        List<Integer> visible = visibleTabs();
        for (int i = 0; i < visible.size(); i++) {
            int index = visible.get(i), x = tabX(i), y = f_97736_;
            boolean selected = index == tab && !searching();
            graphics.m_280509_(x, y + (selected ? 0 : 3), x + 24, y + TAB_HEIGHT + 2, 0xFF2B140A);
            graphics.m_280509_(x + 1, y + (selected ? 1 : 4), x + 23, y + TAB_HEIGHT + 2,
                selected ? 0xFF8A4A26 : 0xFF5C2E18);
            List<ItemStack> entries = tabs.get(index);
            if (!entries.isEmpty()) graphics.m_280480_(entries.get(0), x + 4, y + (selected ? 4 : 6));
        }
        int top = f_97736_ + TAB_HEIGHT;
        graphics.m_280163_(TEXTURE, f_97735_, top, 0, 0, 256, BOOK_HEIGHT, 256, 256);
        graphics.m_280509_(f_97735_ + 136, top + 11, f_97735_ + 210, top + 25, 0xFF5C2E18);

        Component header = searching() ? Component.m_237115_("emi_jei_compat.cookbook.tab.search") : tabName(tab);
        graphics.m_280614_(f_96547_, header, f_97735_ + 38, top + 14, TEXT, false);
        if (shown.isEmpty()) {
            graphics.m_280614_(f_96547_, Component.m_237115_("emi_jei_compat.cookbook.empty"),
                f_97735_ + 16, top + GRID_Y + 4, TEXT, false);
        }
        int start = spread * PER_SPREAD;
        for (int i = start; i < Math.min(shown.size(), start + PER_SPREAD); i++) {
            int[] cell = cell(i - start);
            graphics.m_280480_(shown.get(i), cell[0] + 1, cell[1] + 1);
        }
        ItemStack hovered = stackAt(mouseX, mouseY);
        if (!hovered.m_41619_()) {
            int[] cell = cell(shown.indexOf(hovered) - start);
            graphics.m_280509_(cell[0], cell[1], cell[0] + CELL, cell[1] + CELL, 0x40FFFFFF);
        }
        centered(graphics, Component.m_237110_("emi_jei_compat.cookbook.count", shown.size()), 66, top + 130);
        centered(graphics, Component.m_237110_("emi_jei_compat.cookbook.page", spread + 1, spreads()), 190, top + 130);
    }

    private void centered(GuiGraphics graphics, Component text, int centreX, int y) {
        String value = text.getString();
        graphics.m_280056_(f_96547_, value, f_97735_ + centreX - f_96547_.m_92895_(value) / 2, y, TEXT, false);
    }

    @Override
    protected void m_280003_(GuiGraphics graphics, int mouseX, int mouseY) {
    }

    static List<Component> dogFoodLines(ItemStack stack) {
        List<Component> lines = new ArrayList<>();
        FoodProperties food = stack.m_41720_().m_41473_();
        if (food == null) return lines;
        lines.add(Component.m_237115_("emi_jei_compat.cookbook.dog.header").m_130940_(ChatFormatting.GOLD));
        lines.add(Component.m_237110_("emi_jei_compat.cookbook.dog.hunger",
            food.m_38744_() * DOG_HUNGER_PER_FOOD).m_130940_(ChatFormatting.GRAY));
        for (Pair<MobEffectInstance, Float> effect : food.m_38749_()) {
            if (effect.getFirst().m_19544_().m_19483_() == MobEffectCategory.HARMFUL) continue;
            lines.add(Component.m_237110_("emi_jei_compat.cookbook.dog.effect",
                effect.getFirst().m_19544_().m_19482_()).m_130940_(ChatFormatting.BLUE));
        }
        return lines;
    }

    private Component tabName(int index) {
        return Component.m_237115_("emi_jei_compat.cookbook.tab." + TABS[index]);
    }

    private int tabX(int position) {
        return f_97735_ + 6 + position * 26;
    }

    private int tabAt(double mouseX, double mouseY) {
        if (mouseY < f_97736_ || mouseY >= f_97736_ + TAB_HEIGHT) return -1;
        List<Integer> visible = visibleTabs();
        for (int i = 0; i < visible.size(); i++) {
            if (mouseX >= tabX(i) && mouseX < tabX(i) + 24) return visible.get(i);
        }
        return -1;
    }

    private int[] cell(int offset) {
        int page = offset / PER_PAGE, slot = offset % PER_PAGE;
        return new int[] {
            f_97735_ + PAGE_X[page] + slot % COLUMNS * CELL,
            f_97736_ + TAB_HEIGHT + GRID_Y + slot / COLUMNS * CELL,
        };
    }

    private ItemStack stackAt(double mouseX, double mouseY) {
        int start = spread * PER_SPREAD;
        for (int i = start; i < Math.min(shown.size(), start + PER_SPREAD); i++) {
            int[] cell = cell(i - start);
            if (mouseX >= cell[0] && mouseX < cell[0] + CELL && mouseY >= cell[1] && mouseY < cell[1] + CELL) {
                return shown.get(i);
            }
        }
        return ItemStack.f_41583_;
    }

    private void click() {
        Minecraft.m_91087_().m_91106_().m_120367_(SimpleSoundInstance.m_263171_(SoundEvents.f_12490_, 1.0F));
    }

    private void turnPage(int delta) {
        int next = Math.max(0, Math.min(spreads() - 1, spread + delta));
        if (next == spread) return;
        spread = next;
        Minecraft.m_91087_().m_91106_().m_120367_(SimpleSoundInstance.m_119752_(SoundEvents.f_11713_, 1.0F));
    }

    @Override
    public boolean m_6375_(double mouseX, double mouseY, int button) {
        ItemStack stack = stackAt(mouseX, mouseY);
        if (!stack.m_41619_() && (button == 0 || button == 1)) {
            if (button == 0) EmiApi.displayRecipes(EmiStack.of(stack));
            else EmiApi.displayUses(EmiStack.of(stack));
            return true;
        }
        int clickedTab = tabAt(mouseX, mouseY);
        if (clickedTab >= 0) {
            tab = lastTab = clickedTab;
            spread = 0;
            search.m_94144_("");
            refresh();
            click();
            return true;
        }
        int footer = f_97736_ + TAB_HEIGHT + 128;
        if (mouseY >= footer && mouseY < footer + 12) {
            int x = (int) mouseX - f_97735_;
            if (x >= 150 && x < 178) { turnPage(-1); return true; }
            if (x >= 202 && x < 230) { turnPage(1); return true; }
        }
        boolean handled = super.m_6375_(mouseX, mouseY, button);
        if (!search.m_5953_(mouseX, mouseY)) m_7522_(null);
        return handled;
    }

    @Override
    public boolean m_6050_(double mouseX, double mouseY, double delta) {
        turnPage(delta > 0 ? -1 : 1);
        return true;
    }

    @Override
    public boolean m_7933_(int keyCode, int scanCode, int modifiers) {
        if (keyCode != 256 && search.m_93696_() && search.m_94204_()) {
            search.m_7933_(keyCode, scanCode, modifiers);
            return true;
        }
        if (keyCode == 266) { turnPage(-1); return true; }
        if (keyCode == 267) { turnPage(1); return true; }
        return super.m_7933_(keyCode, scanCode, modifiers);
    }

    @Override
    protected void m_181908_() {
        search.m_94120_();
    }

    @Override
    protected void m_6597_(Slot slot, int slotId, int button, ClickType type) {
    }
}
