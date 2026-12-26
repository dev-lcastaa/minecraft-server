package clientfixes.emi;

import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.render.EmiTexture;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.registries.ForgeRegistries;
import umpaz.farmersrespite.common.crafting.KettlePouringRecipe;
import umpaz.farmersrespite.common.crafting.KettleRecipe;
import umpaz.farmersrespite.common.registry.FRRecipeTypes;

import java.util.ArrayList;
import java.util.List;

/**
 * One EMI page per kettle brew, listing the bottled drinks it pours as outputs. Without it a kettle
 * drink has no item recipe in EMI, so neither recipe lookup nor the Ultimate Cookbook finds it.
 */
final class KettleEmi {
    private static final EmiRecipeCategory CATEGORY = new EmiRecipeCategory(
        new ResourceLocation("emi_jei_compat", "kettle"), EmiStack.of(item("farmersrespite:kettle"))) {
            @Override
            public Component getName() {
                return Component.m_237115_("emi_jei_compat.category.kettle");
            }
        };

    private KettleEmi() { }

    private static net.minecraft.world.item.Item item(String id) {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
    }

    static void register(EmiRegistry registry) {
        registry.addCategory(CATEGORY);
        registry.addWorkstation(CATEGORY, EmiStack.of(item("farmersrespite:kettle")));
        List<KettlePouringRecipe> pours = registry.getRecipeManager().m_44013_(FRRecipeTypes.KETTLE_POURING.get());
        List<KettlePouringRecipe> unbrewed = new ArrayList<>(pours);
        for (KettleRecipe brew : registry.getRecipeManager().m_44013_(FRRecipeTypes.BREWING.get())) {
            // Boiling water has no ingredients and pours nothing new.
            if (brew.m_7527_().isEmpty()) continue;
            List<EmiIngredient> inputs = new ArrayList<>();
            inputs.add(EmiStack.of(brew.getFluidIn().getFluid(), brew.getFluidIn().getAmount()));
            for (Ingredient ingredient : brew.m_7527_()) inputs.add(EmiIngredient.of(ingredient));
            List<KettlePouringRecipe> poured = pours.stream()
                .filter(pour -> pour.getFluid() == brew.getFluidOut().getFluid()).toList();
            unbrewed.removeAll(poured);
            List<EmiStack> outputs = new ArrayList<>(poured.stream().map(pour -> EmiStack.of(pour.getOutput())).toList());
            EmiStack container = poured.isEmpty() ? EmiStack.EMPTY : EmiStack.of(poured.get(0).getContainer());
            outputs.add(EmiStack.of(brew.getFluidOut().getFluid(), brew.getFluidOut().getAmount()));
            registry.addRecipe(new Page(id("brew", brew.m_6423_()), inputs, container, outputs));
        }
        for (KettlePouringRecipe pour : unbrewed) {
            registry.addRecipe(new Page(id("pour", pour.m_6423_()),
                List.of(EmiStack.of(pour.getFluid(), pour.getAmount())),
                EmiStack.of(pour.getContainer()), List.of(EmiStack.of(pour.getOutput()))));
        }
    }

    private static ResourceLocation id(String kind, ResourceLocation recipe) {
        return new ResourceLocation("emi_jei_compat",
            "/kettle/" + kind + "/" + recipe.m_135827_() + "/" + recipe.m_135815_());
    }

    private static final class Page extends BasicEmiRecipe {
        private final List<EmiIngredient> brewed;
        private final EmiStack container;

        private Page(ResourceLocation id, List<EmiIngredient> brewed, EmiStack container, List<EmiStack> results) {
            super(CATEGORY, id, 140, 40);
            this.brewed = brewed;
            this.container = container;
            inputs.addAll(brewed);
            if (!container.isEmpty()) inputs.add(container);
            outputs.addAll(results);
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            // Fluid first, then up to four ingredients.
            widgets.addSlot(brewed.get(0), 0, 11);
            for (int i = 1; i < brewed.size(); i++) {
                widgets.addSlot(brewed.get(i), 20 + (i - 1) % 2 * 18, 2 + (i - 1) / 2 * 18);
            }
            widgets.addTexture(EmiTexture.EMPTY_ARROW, 62, 12);
            if (!container.isEmpty()) widgets.addSlot(container, 90, 22);
            widgets.addSlot(outputs.get(0), 114, 7).large(true).recipeContext(this);
        }
    }
}
