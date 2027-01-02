package serverfixes.contracts;

import net.minecraft.tags.TagKey;
import net.minecraft.tags.ItemTags;
import dev.flomik.farmerscontracts.contract.GeneratedLine;
import dev.flomik.farmerscontracts.contract.ContractGenerator;
import java.util.stream.IntStream;
import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import dev.flomik.farmerscontracts.contract.RecipeCostSolver;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import umpaz.farmersrespite.common.crafting.KettlePouringRecipe;
import umpaz.farmersrespite.common.crafting.KettleRecipe;
import vectorwing.farmersdelight.common.crafting.CuttingBoardRecipe;

public final class Compat {
    /** Contract XP points per unit of contract worth (upstream 1.0); cooking itself pays levels. */
    public static final double XP_PER_WORTH = 0.25D;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static RecipeManager priced;

    private Compat() { }

    /** Replaces the upstream raw-JSON reload: translates station recipes now, final recipes on first use. */
    public static synchronized void reload(Map<ResourceLocation, JsonElement> raw) {
        priced = null;
        RecipeCostSolver.reload(RecipeTranslator.translateAll(raw, Map.of()));
    }

    /** Called before every price lookup; re-indexes once per live RecipeManager (KubeJS edits included). */
    public static synchronized void refresh() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        RecipeManager manager = server.m_129894_();
        if (manager == null || manager == priced) return;
        priced = manager;
        try {
            RegistryAccess access = server.m_206579_();
            Map<ResourceLocation, JsonElement> recipes = new LinkedHashMap<>();
            int skipped = 0;
            for (Recipe<?> recipe : manager.m_44051_()) {
                try {
                    JsonObject json = describe(recipe, access);
                    if (json != null) recipes.put(recipe.m_6423_(), json);
                } catch (RuntimeException | LinkageError error) {
                    skipped++;
                }
            }
            Map<String, String> buckets = new LinkedHashMap<>();
            for (Fluid fluid : ForgeRegistries.FLUIDS) {
                Item bucket = fluid.m_6859_();
                ResourceLocation fluidId = ForgeRegistries.FLUIDS.getKey(fluid);
                if (bucket != null && bucket != Items.f_41852_ && fluidId != null)
                    buckets.put(fluidId.toString(), ForgeRegistries.ITEMS.getKey(bucket).toString());
            }
            RecipeCostSolver.reload(RecipeTranslator.translateAll(recipes, buckets));
            LOGGER.info("Contracts compat priced {} loaded recipes ({} unreadable)", recipes.size(), skipped);
        } catch (RuntimeException error) {
            LOGGER.error("Contracts compat could not index loaded recipes; keeping datapack prices", error);
        }
    }

    static JsonObject describe(Recipe<?> recipe, RegistryAccess access) {
        ResourceLocation serializerId = ForgeRegistries.RECIPE_SERIALIZERS.getKey(recipe.m_7707_());
        String serializer = serializerId == null ? "" : serializerId.toString();
        switch (serializer) {
            case "farmersrespite:brewing":
                return recipe instanceof KettleRecipe kettle ? Respite.brewing(kettle) : null;
            case "farmersrespite:kettle_pouring":
                return recipe instanceof KettlePouringRecipe pouring ? Respite.pouring(pouring) : null;
            case "farmersdelight:cutting":
                return recipe instanceof CuttingBoardRecipe cutting ? cutting(cutting) : null;
            default:
                break;
        }
        RecipeType<?> type = recipe.m_6671_();
        boolean pot = serializer.equals("farmersdelight:cooking") || serializer.equals("dungeonsdelight:monster_cooking");
        boolean vanilla = type == RecipeType.f_44107_ && !recipe.m_5598_() || type == RecipeType.f_44108_
            || type == RecipeType.f_44109_ || type == RecipeType.f_44110_ || type == RecipeType.f_44111_;
        if (!pot && !vanilla) return null;
        ItemStack result = recipe.m_8043_(access);
        if (result == null || result.m_41619_()) return null;
        return RecipeTranslator.shapeless(ingredients(recipe), id(result), result.m_41613_());
    }

    private static JsonObject cutting(CuttingBoardRecipe recipe) {
        JsonArray results = new JsonArray();
        for (ItemStack stack : recipe.getResults()) {
            if (stack.m_41619_()) continue;
            JsonObject output = RecipeTranslator.item(id(stack));
            output.addProperty("count", stack.m_41613_());
            JsonObject entry = new JsonObject();
            entry.add("item", output);
            results.add(entry);
        }
        JsonObject json = new JsonObject();
        json.addProperty("type", "farmersdelight:cutting");
        json.add("ingredients", ingredients(recipe));
        json.add("result", results);
        return json;
    }

    private static JsonArray ingredients(Recipe<?> recipe) {
        JsonArray out = new JsonArray();
        for (Ingredient ingredient : recipe.m_7527_()) {
            if (ingredient.m_43947_()) continue;
            out.add(ingredient(ingredient));
        }
        return out;
    }

    private static JsonElement ingredient(Ingredient ingredient) {
        try {
            return ingredient.m_43942_();
        } catch (RuntimeException unsupported) {
            // Custom (e.g. KubeJS) ingredients may not serialize; price their cheapest concrete match.
            JsonArray alternatives = new JsonArray();
            for (ItemStack stack : ingredient.m_43908_()) alternatives.add(RecipeTranslator.item(id(stack)));
            return alternatives;
        }
    }

    private static String id(ItemStack stack) {
        return ForgeRegistries.ITEMS.getKey(stack.m_41720_()).toString();
    }

    private static final class Respite {
        static JsonObject brewing(KettleRecipe recipe) {
            JsonObject json = new JsonObject();
            json.addProperty("type", "farmersrespite:brewing");
            json.add("ingredients", ingredients(recipe));
            FluidStack in = recipe.getFluidIn();
            if (in != null && !in.isEmpty()) json.add("base", fluid(in));
            FluidStack out = recipe.getFluidOut();
            if (out == null || out.isEmpty()) return null;
            json.add("result", fluid(out));
            return json;
        }

        static JsonObject pouring(KettlePouringRecipe recipe) {
            ItemStack output = recipe.getOutput();
            if (output == null || output.m_41619_()) return null;
            JsonObject json = new JsonObject();
            json.addProperty("type", "farmersrespite:kettle_pouring");
            json.addProperty("fluid", ForgeRegistries.FLUIDS.getKey(recipe.getFluid()).toString());
            json.addProperty("amount", recipe.getAmount());
            JsonObject result = RecipeTranslator.item(id(output));
            result.addProperty("count", output.m_41613_());
            json.add("output", result);
            return json;
        }

        private static JsonObject fluid(FluidStack stack) {
            JsonObject json = new JsonObject();
            json.addProperty("fluid", ForgeRegistries.FLUIDS.getKey(stack.getFluid()).toString());
            json.addProperty("count", stack.getAmount());
            return json;
        }
    }
    private static final List<TagKey<Item>> TIERS = IntStream.rangeClosed(1, 4)
        .mapToObj(tier -> ItemTags.create(new ResourceLocation("cravings", "reward_tier_" + tier))).toList();

    /** The food's tier from the Cravings tags the pack fills from its food catalog. */
    private static int tier(ItemStack stack) {
        for (int tier = 4; tier > 1; tier--) {
            if (stack.m_204117_(TIERS.get(tier - 1))) return tier;
        }
        return 1;
    }

    /** Called by the coremod on each generated contract: harder food pays more. */
    public static Optional<ContractGenerator.SimulationResult> payByTier(
            Optional<ContractGenerator.SimulationResult> generated) {
        if (generated.isEmpty()) return generated;
        ContractGenerator.SimulationResult result = generated.get();
        List<GeneratedLine> objectives = result.objectives();
        int[] tiers = objectives.stream().mapToInt(line -> tier(line.stack())).toArray();
        double factor = TierPay.factor(tiers, objectives.stream().mapToDouble(GeneratedLine::worth).toArray());
        int highest = IntStream.of(tiers).max().orElse(1);

        List<GeneratedLine> rewards = new ArrayList<>();
        int baseEmeralds = 0;
        for (GeneratedLine line : result.rewards()) {
            if (!line.stack().m_150930_(Items.f_42616_)) {
                rewards.add(line);
                continue;
            }
            baseEmeralds += line.amount();
            add(rewards, line.stack(), (int) Math.round(line.amount() * factor), line.worth() * factor);
        }
        add(rewards, new ItemStack(Items.f_42415_), TierPay.diamonds(highest, baseEmeralds), 0);
        add(rewards, new ItemStack(Items.f_42612_), TierPay.experienceBottles(highest, baseEmeralds), 0);
        return Optional.of(new ContractGenerator.SimulationResult(objectives, rewards,
            (int) Math.round(result.xp() * factor), result.targetWorth()));
    }

    /** Appends a reward in stacks no larger than the item allows. */
    private static void add(List<GeneratedLine> rewards, ItemStack stack, int amount, double worth) {
        int stacks = stack.m_41741_();
        for (int left = amount; left > 0; left -= stacks) {
            int count = Math.min(left, stacks);
            rewards.add(new GeneratedLine(stack.m_41777_(), count, worth * count / amount));
        }
    }
}
