package serverfixes.hydration;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmokerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.registries.ForgeRegistries;
import vectorwing.farmersdelight.common.block.FeastBlock;
import umpaz.farmersrespite.common.block.entity.KettleBlockEntity;
import umpaz.farmersrespite.common.crafting.KettleRecipe;
import umpaz.farmersrespite.common.crafting.KettlePouringRecipe;

public final class Cooking {
    private static final Map<Item, FoodProperties> BALANCED = new IdentityHashMap<>();
    private static final Map<String, FoodTarget> FOOD_REBALANCE = loadFoodRebalance();
    private static final TagKey<Item> REGULAR = TagKey.m_203882_(Registries.f_256913_, new ResourceLocation("cravings:regular_food"));
    private static final TagKey<Item> BIG = TagKey.m_203882_(Registries.f_256913_, new ResourceLocation("cravings:big_meal"));
    private static final String OWNER = "CookingCompatOwner";
    private static final String SPENT = "CookingCompatPlaced";
    private static final String BREW = "CookingCompatBrewCredits";
    private static final String PENDING = "CookingCompatPendingServings";
    private static final String POT = "CookingCompatPotServings";
    private static final ResourceLocation UNBOTTLED_SMOKE = new ResourceLocation("kubejs", "unbottled_liquid_smoke");
    private static final ResourceLocation LIQUID_SMOKE = new ResourceLocation("kubejs", "liquid_smoke");
    private static final ResourceLocation BBQ_FEAST = new ResourceLocation("skillet_compat", "bbq_ribs_feast");
    private static final ResourceLocation DEFAULT_THIRST_ICONS =
        new ResourceLocation("thirst", "textures/gui/thirst_icons.png");
    private static final ResourceLocation THIRST_ICONS =
        new ResourceLocation("hydration_compat", "textures/gui/thirst_icons.png");
    private static final ResourceLocation THIRST_NOURISHMENT_ICONS =
        new ResourceLocation("hydration_compat", "textures/gui/thirst_nourishment_icons.png");
    private static final int SMOKER_OUTPUT = 2;

    private static final class FoodTarget {
        String tier;
        Integer nutrition;
        Float saturation;
        Float experience;
    }

    private Cooking() { }

    private static boolean unbottledSmoke(ItemStack stack) {
        return !stack.m_41619_() && UNBOTTLED_SMOKE.equals(ForgeRegistries.ITEMS.getKey(stack.m_41720_()));
    }

    public static boolean bottleSmokerOutput(AbstractContainerMenu menu, int slot, ClickType click, Player player) {
        if (!(menu instanceof SmokerMenu) || slot != SMOKER_OUTPUT) return false;
        Slot output = menu.m_38853_(slot);
        if (!unbottledSmoke(output.m_7993_())) return false;
        if (click != ClickType.PICKUP) return true;
        ItemStack cursor = menu.m_142621_();
        if (!cursor.m_150930_(Items.f_42590_)) return true;
        if (!ForgeRegistries.ITEMS.containsKey(LIQUID_SMOKE))
            throw new IllegalStateException("Missing bottled Liquid Smoke item");
        ItemStack filled = new ItemStack(ForgeRegistries.ITEMS.getValue(LIQUID_SMOKE));
        if (cursor.m_41613_() == 1) {
            menu.m_142503_(filled);
        } else {
            var inventory = player.m_150109_();
            int destination = inventory.m_36050_(filled);
            if (destination < 0) destination = inventory.m_36062_();
            if (destination < 0 || !inventory.m_36040_(destination, filled)) return true;
            cursor.m_41774_(1);
        }
        output.f_40218_.m_7407_(SMOKER_OUTPUT, 1);
        output.m_6654_();
        return true;
    }

    public static boolean canPickUpCookingOutput(boolean allowed, Slot slot) {
        return allowed && (!(slot instanceof FurnaceResultSlot) || !unbottledSmoke(slot.m_7993_()));
    }

    public static boolean canExtractCookingOutput(boolean allowed, BlockEntity furnace, int slot, ItemStack stack) {
        return allowed && (!(furnace instanceof SmokerBlockEntity) || slot != SMOKER_OUTPUT || !unbottledSmoke(stack));
    }

    public static void dropFurnaceContents(Level level, BlockPos pos, Container furnace) {
        if (furnace instanceof SmokerBlockEntity && unbottledSmoke(furnace.m_8020_(SMOKER_OUTPUT)))
            furnace.m_8016_(SMOKER_OUTPUT);
        Containers.m_19002_(level, pos, furnace);
    }

    private static Map<String, FoodTarget> loadFoodRebalance() {
        var stream = Cooking.class.getResourceAsStream("/food_rebalance.json");
        if (stream == null) throw new IllegalStateException("Missing food rebalance data");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return new Gson().fromJson(reader, new TypeToken<Map<String, FoodTarget>>() {}.getType());
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read food rebalance data", error);
        }
    }

    private static boolean eligible(ItemStack output) {
        if (output.m_41619_()) return false;
        if (output.m_204117_(REGULAR) || output.m_204117_(BIG)) return true;
        if (!(output.m_41720_() instanceof BlockItem blockItem)
                || !(blockItem.m_40614_() instanceof FeastBlock feast)
                || !BBQ_FEAST.equals(ForgeRegistries.BLOCKS.getKey(feast))) return false;
        FoodTarget target = FOOD_REBALANCE.get(foodId(output));
        return target != null && target.experience != null
            && target.nutrition != null && target.saturation != null;
    }

    private static boolean rewardEligible(ItemStack output) {
        if (output.m_41619_()) return false;
        String id = foodId(output);
        return eligible(output) || drink(id);
    }

    private static String foodId(ItemStack stack) {
        Item item = stack.m_41720_();
        if (item instanceof BlockItem blockItem && blockItem.m_40614_() instanceof FeastBlock feast)
            item = feast.servingItem.get();
        return String.valueOf(ForgeRegistries.ITEMS.getKey(item));
    }

    public static float pointExperience(float original, Recipe<?> recipe, Level level) {
        if (recipe instanceof KettleRecipe brew) {
            for (Recipe<?> candidate : level.m_7465_().m_44051_()) {
                if (candidate instanceof KettlePouringRecipe pour
                        && pour.getFluid() == brew.getFluidOut().getFluid() && rewardEligible(pour.getOutput()))
                    return CookingRules.pointExperience(original, true);
            }
            return original;
        }
        return CookingRules.pointExperience(original, eligible(recipe.m_8043_(level.m_9598_())));
    }

    public static boolean drink(String id) {
        FoodTarget target = FOOD_REBALANCE.get(id);
        return target != null && "drink".equals(target.tier) || CookingRules.drink(id);
    }

    public static float saturation(String id, int nutrition, float original, boolean plated) {
        return CookingRules.saturation(id, nutrition, original, plated);
    }

    public static FoodProperties food(FoodProperties original, Item item) {
        if (original == null) return null;
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        if (key == null) return original;
        FoodProperties cached = BALANCED.get(item);
        if (cached != null) return cached;
        String id = key.toString();
        Item remainder = item.m_41469_();
        String container = remainder == null ? "" : String.valueOf(ForgeRegistries.ITEMS.getKey(remainder));
        boolean plated = container.endsWith(":bowl") || container.endsWith("_bowl")
            || container.endsWith(":plate") || container.endsWith("_plate");
        FoodTarget target = FOOD_REBALANCE.get(id);
        FoodProperties balanced = "minecraft:honey_bottle".equals(id)
            ? CookingRules.honeyFood(original)
            : target != null && "drink".equals(target.tier) || CookingRules.drink(id)
            ? CookingRules.drinkFood(original)
            : target != null && target.nutrition != null && target.saturation != null
            && target.nutrition > 0
            ? CookingRules.rebalancedFood(original, target.nutrition, target.saturation, null)
            : CookingRules.food(original, id, plated);
        if (target != null && CookingRules.monsterFood(id, target.tier)) {
            MobEffect hunger = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation("minecraft:hunger"));
            if (hunger == null) throw new IllegalStateException("Missing Minecraft Hunger effect");
            balanced = CookingRules.withHunger(balanced, hunger);
        }
        BALANCED.put(item, balanced);
        return balanced;
    }

    public static void cakeBite(FoodData foodData, int nutrition, float saturationModifier) {
        CookingRules.cakeBite(foodData, nutrition, saturationModifier);
    }

    public static void points(Player player, int count, boolean bigMeal) {
        if (player == null || count <= 0 || player.m_9236_().m_5776_() || player.m_7500_()) return;
        int reward = CookingRules.claimExperience(player.getPersistentData(), count, bigMeal);
        if (reward > 0) player.m_6756_(reward);
    }

    public static void serving(ItemStack stack, Player player, int count) {
        if (count <= 0) return;
        String id = foodId(stack);
        FoodTarget target = FOOD_REBALANCE.get(id);
        boolean drink = drink(id);
        if (!eligible(stack) && !drink) return;
        int experience = CookingRules.servingExperienceHundredths(
            target == null ? null : target.experience,
            stack.m_204117_(BIG), drink);
        if (experience > 0) points(player, count, experience);
    }

    public static void skilletServing(ItemStack stack, Player player, int count) {
        if (stack.m_41619_() || count <= 0 || player == null
                || player.m_9236_().m_5776_() || player.m_7500_()) return;
        String id = String.valueOf(ForgeRegistries.ITEMS.getKey(stack.m_41720_()));
        FoodTarget target = FOOD_REBALANCE.get(id);
        if (target != null && target.experience != null)
            points(player, count, Math.round(target.experience * 100));
    }

    private static void points(Player player, int count, int experienceHundredths) {
        if (player == null || count <= 0 || player.m_9236_().m_5776_() || player.m_7500_()) return;
        int reward = CookingRules.claimExperience(player.getPersistentData(), count, experienceHundredths);
        if (reward > 0) player.m_6756_(reward);
    }

    public static void cooked(boolean success, BlockEntity pot, Recipe<?> recipe) {
        if (!success || pot.m_58904_() == null || pot.m_58904_().m_5776_()) return;
        ItemStack output = recipe.m_8043_(pot.m_58904_().m_9598_());
        if (!eligible(output)) return;
        CompoundTag ledger = pot.getPersistentData().m_128469_(POT);
        CookingRules.grantCredits(ledger, String.valueOf(ForgeRegistries.ITEMS.getKey(output.m_41720_())),
            output.m_41613_(), success);
        pot.getPersistentData().m_128365_(POT, ledger);
        pot.m_6596_();
    }

    public static void potServing(ItemStack output, BlockEntity pot, Player player, int requested) {
        if (player.m_9236_().m_5776_() || requested <= 0 || !eligible(output)) return;
        CompoundTag ledger = pot.getPersistentData().m_128469_(POT);
        int count = CookingRules.claimCredits(ledger,
            String.valueOf(ForgeRegistries.ITEMS.getKey(output.m_41720_())), requested);
        pot.getPersistentData().m_128365_(POT, ledger);
        pot.m_6596_();
        serving(output, player, count);
    }

    public static CompoundTag savedPotCredits(CompoundTag tag, BlockEntity pot) {
        CompoundTag forgeData = tag.m_128469_("ForgeData");
        forgeData.m_128365_(POT, pot.getPersistentData().m_128469_(POT).m_6426_());
        tag.m_128365_("ForgeData", forgeData);
        return tag;
    }

    public static void finishedDrink(Player player, ItemStack stack) {
        if (player.m_9236_().m_5776_()) return;
        String id = String.valueOf(ForgeRegistries.ITEMS.getKey(stack.m_41720_()));
        if (dirtyWater(stack))
            player.m_7292_(new MobEffectInstance(requiredEffect("kubejs:thirst"), 900));
        if (!drink(id)) return;
        if ("minecraft:honey_bottle".equals(id))
            player.m_7292_(new MobEffectInstance(requiredEffect("kubejs:thirst"), 900));
        int nourishment = CookingRules.nourishmentTicks(id);
        if (nourishment > 0)
            player.m_7292_(new MobEffectInstance(requiredEffect("kubejs:thirst_nourishment"), nourishment));
        if (isTea(id))
            player.m_7292_(new MobEffectInstance(requiredEffect("farmersdelight:comfort"), 1200));
    }

    private static boolean dirtyWater(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.m_41720_());
        if (new ResourceLocation("toughasnails", "dirty_water_bottle").equals(id)) return true;
        return stack.m_150930_(Items.f_42589_)
            && PotionUtils.m_43579_(stack) == Potions.f_43599_
            && CookingRules.dirtyWater(stack.m_41783_());
    }

    private static boolean isTea(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        // Every hot tea, coffee, cocoa and cider warms and comforts.
        return path.contains("tea") || path.contains("latte") || path.contains("mocha")
            || path.contains("coffee") || path.contains("hot_cocoa") || path.contains("cider");
    }

    private static MobEffect requiredEffect(String id) {
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(id));
        if (effect == null) throw new IllegalStateException("Missing cooking effect " + id);
        return effect;
    }

    public static float thirstExhaustion(Player player, float amount) {
        return CookingRules.thirstExhaustion(
            amount, player.m_21023_(requiredEffect("kubejs:thirst_nourishment")));
    }

    public static ResourceLocation thirstIcons(Player player) {
        if (player == null) return DEFAULT_THIRST_ICONS;
        if (player.m_21023_(requiredEffect("kubejs:thirst_nourishment")))
            return THIRST_NOURISHMENT_ICONS;
        if (player.m_21023_(requiredEffect("kubejs:thirst"))) return THIRST_ICONS;
        return DEFAULT_THIRST_ICONS;
    }

    public static float thirstEffectExhaustion(Player player) {
        MobEffectInstance effect = player.m_21124_(requiredEffect("kubejs:thirst"));
        return CookingRules.thirstEffectExhaustion(effect == null ? -1 : effect.m_19564_());
    }

    public static float thirstHungerEffectExhaustion(Player player) {
        return CookingRules.thirstHungerEffectExhaustion(
            player.m_21023_(requiredEffect("kubejs:thirst_nourishment")));
    }

    public static void skilletOwner(ItemStack remainder, BlockEntity skillet, Player player, int before) {
        if (!player.m_9236_().m_5776_() && remainder.m_41613_() < before) {
            skillet.getPersistentData().m_128362_(OWNER, player.m_20148_());
            skillet.m_6596_();
        }
    }

    public static void skilletOutput(ItemStack output, BlockEntity skillet) {
        if (!(skillet.m_58904_() instanceof ServerLevel level) || !skillet.getPersistentData().m_128403_(OWNER)) return;
        Player player = level.m_46003_(skillet.getPersistentData().m_128342_(OWNER));
        skilletServing(output, player, output.m_41613_());
    }

    public static void brewed(KettleBlockEntity kettle, boolean success) {
        if (success) {
            // Credits belong to actual brewing, not arbitrary bottles emptied into a kettle.
            kettle.getPersistentData().m_128405_(BREW, kettle.getFluidTank().getFluidAmount());
            kettle.m_6596_();
        }
    }

    public static void pourCompleted(ItemStack output, KettleBlockEntity kettle, int before) {
        int drained = before - kettle.getFluidTank().getFluidAmount();
        int volume = kettle.getPersistentData().m_128451_(BREW);
        int generated = CookingRules.pourCredits(volume, drained, output.m_41613_());
        if (drained < 0) {
            kettle.getPersistentData().m_128405_(BREW, 0);
        } else if (generated > 0) {
            kettle.getPersistentData().m_128405_(BREW, volume - drained);
            kettle.getPersistentData().m_128405_(PENDING,
                kettle.getPersistentData().m_128451_(PENDING) + generated);
            kettle.m_6596_();
        }
    }

    public static void kettleServing(ItemStack output, KettleBlockEntity kettle, Player player, int count) {
        if (player.m_9236_().m_5776_() || count <= 0) return;
        int pending = kettle.getPersistentData().m_128451_(PENDING);
        int servings = Math.min(pending, count);
        if (servings > 0) {
            serving(output, player, servings);
            kettle.getPersistentData().m_128405_(PENDING, pending - servings);
            kettle.m_6596_();
        }
    }

    public static ItemStack poured(ItemStack output, KettleBlockEntity kettle, Player player, int before) {
        if (before > kettle.getFluidTank().getFluidAmount())
            kettleServing(output, kettle, player, output.m_41613_());
        return output;
    }

    public static void placed(BlockPlaceContext context, ItemStack before, InteractionResult result) {
        Player player = context.m_43723_();
        if (!result.m_19077_() || player == null
                || before.m_41783_() != null && before.m_41783_().m_128471_(SPENT)) return;
        Block placed = context.m_43725_().m_8055_(context.m_8083_()).m_60734_();
        if (placed instanceof FeastBlock && !BBQ_FEAST.equals(ForgeRegistries.BLOCKS.getKey(placed)))
            points(player, 1, true);
    }

    public static List<ItemStack> drops(List<ItemStack> drops, BlockState state) {
        if (state.m_60734_() instanceof FeastBlock)
            for (ItemStack stack : drops)
                if (stack.m_41720_() instanceof BlockItem item && item.m_40614_() instanceof FeastBlock)
                    stack.m_41784_().m_128379_(SPENT, true);
        return drops;
    }
}
