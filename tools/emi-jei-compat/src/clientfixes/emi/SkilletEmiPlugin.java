package clientfixes.emi;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.render.EmiTexture;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.common.crafting.IShapedRecipe;
import net.minecraftforge.registries.ForgeRegistries;
import serverfixes.skillet.SkilletRecipe;
import vectorwing.farmersdelight.common.registry.ModItems;

import java.util.List;

@EmiEntrypoint
public final class SkilletEmiPlugin implements EmiPlugin {
    private static final ResourceLocation CATEGORY_ID = new ResourceLocation("skillet_compat", "skillet_crafting");
    private static final String[] PHASE_SIX_ITEMS = {
        "kubejs:unbottled_liquid_smoke",
        "kubejs:liquid_smoke",
        "kubejs:bbq_sauce",
        "kubejs:chicken_alfredo",
        "kubejs:rack_roast",
        "kubejs:rib_mushroom_pot",
        "kubejs:lobster_mac_and_cheese",
        "kubejs:ham_and_potato_hash",
        "kubejs:mushroom_stuffed_baked_potato",
        "kubejs:brisket_mac_and_cheese",
        "kubejs:butter_chicken",
        "skillet_compat:bbq_ribs_feast",
        "skillet_compat:bbq_ribs_serving",
    };
    private static final EmiRecipeCategory CATEGORY = new EmiRecipeCategory(
        CATEGORY_ID, EmiStack.of(ModItems.SKILLET.get())) {
            @Override
            public Component getName() {
                return Component.m_237115_("emi_jei_compat.category.skillet");
            }
        };
    private static final AbstractContainerMenu RECIPE_MENU = new AbstractContainerMenu(null, -1) {
        @Override public ItemStack m_7648_(Player player, int index) { return ItemStack.f_41583_; }
        @Override public boolean m_6875_(Player player) { return false; }
    };

    @Override
    public void register(EmiRegistry registry) {
        serverfixes.skillet.UltimateCookbookItem.opener = CookbookScreen::open;
        registry.addCategory(CATEGORY);
        registry.addWorkstation(CATEGORY, EmiStack.of(ModItems.SKILLET.get()));
        for (String id : PHASE_SIX_ITEMS) {
            ResourceLocation itemId = new ResourceLocation(id);
            if (!ForgeRegistries.ITEMS.containsKey(itemId)) {
                throw new IllegalStateException("Missing Phase 6 EMI item: " + itemId);
            }
            addMissingStack(registry, EmiStack.of(ForgeRegistries.ITEMS.getValue(itemId)));
        }

        for (SkilletRecipe recipe : registry.getRecipeManager().m_44013_(SkilletRecipe.TYPE)) {
            registry.addRecipe(new SkilletEmiRecipe(recipe));
        }

        KettleEmi.register(registry);
        // Every KubeJS food, drink and ingredient must be listed so its recipe can be looked up.
        for (var item : ForgeRegistries.ITEMS.getValues()) {
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(item);
            if (itemId != null && itemId.m_135827_().equals("kubejs")) addMissingStack(registry, EmiStack.of(item));
        }

        boolean foundUpgradedDrink = false;
        for (var item : ForgeRegistries.ITEMS.getValues()) {
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(item);
            if (itemId != null && itemId.m_135827_().equals("kubejs")
                    && itemId.m_135815_().startsWith("thirst_nourished_")) {
                foundUpgradedDrink = true;
                addMissingStack(registry, EmiStack.of(item));
            }
        }
        if (!foundUpgradedDrink) throw new IllegalStateException("No Thirst Nourishment drinks registered");
    }

    private static void addMissingStack(EmiRegistry registry, EmiStack stack) {
        if (!EmiApi.getIndexStacks().contains(stack)) registry.addEmiStack(stack);
    }

    private static final class SkilletEmiRecipe extends BasicEmiRecipe {
        private final SkilletRecipe recipe;
        private final List<EmiStack> containers;
        private final boolean shaped;
        private final Ingredient[] inputGrid = new Ingredient[9];

        private SkilletEmiRecipe(SkilletRecipe recipe) {
            super(CATEGORY, recipe.m_6423_(), 162, 76);
            this.recipe = recipe;

            List<Ingredient> ingredients = recipe.m_7527_();
            Recipe<CraftingContainer> wrapped = recipe.wrappedRecipe();
            shaped = wrapped instanceof IShapedRecipe<?>;
            int width = wrapped instanceof IShapedRecipe<?> pattern ? pattern.getRecipeWidth() : 3;
            for (int i = 0; i < ingredients.size(); i++) {
                Ingredient ingredient = ingredients.get(i);
                if (ingredient == Ingredient.f_43901_) continue;
                inputs.add(EmiIngredient.of(ingredient));
                inputGrid[i / width * 3 + i % width] = ingredient;
            }

            ItemStack result = recipe.m_8043_(Minecraft.m_91087_().f_91073_.m_9598_());
            outputs.add(EmiStack.of(result));
            containers = findContainers(recipe, inputGrid);
        }

        @Override
        public Recipe<?> getBackingRecipe() {
            return recipe;
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            for (int i = 0; i < inputGrid.length; i++) {
                Ingredient ingredient = inputGrid[i];
                widgets.addSlot(ingredient == null ? EmiStack.EMPTY : EmiIngredient.of(ingredient),
                    i % 3 * 18, i / 3 * 18);
            }
            if (!shaped) widgets.addTexture(EmiTexture.SHAPELESS, 57, 0);
            int durationMs = (int) Math.min(Integer.MAX_VALUE, recipe.cookTime() * 50L);
            widgets.addFillingArrow(76, 19, durationMs);
            widgets.addTooltipText(List.of(Component.m_237110_(
                "emi_jei_compat.skillet.cook_time", recipe.cookTime() / 20.0)), 76, 19, 24, 17);
            widgets.addSlot(outputs.get(0), 119, 14).large(true).recipeContext(this);
            for (int i = 0; i < containers.size(); i++) {
                widgets.addSlot(containers.get(i), i * 18, 58)
                    .appendTooltip(Component.m_237115_("emi_jei_compat.skillet.container_returned"));
            }
        }

        private static List<EmiStack> findContainers(SkilletRecipe recipe, Ingredient[] inputGrid) {
            CraftingContainer grid = new TransientCraftingContainer(RECIPE_MENU, 3, 3);
            for (int i = 0; i < inputGrid.length; i++) {
                if (inputGrid[i] == null) continue;
                ItemStack[] choices = inputGrid[i].m_43908_();
                if (choices.length > 0) grid.m_6836_(i, choices[0].m_41777_());
            }
            return recipe.m_7457_(grid).stream()
                .filter(stack -> !stack.m_41619_()).map(EmiStack::of).toList();
        }
    }
}
