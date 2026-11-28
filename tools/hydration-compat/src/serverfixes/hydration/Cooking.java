package serverfixes.hydration;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.block.entity.BlockEntity;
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
    private static final TagKey<Item> REGULAR = TagKey.m_203882_(Registries.f_256913_, new ResourceLocation("cravings:regular_food"));
    private static final TagKey<Item> BIG = TagKey.m_203882_(Registries.f_256913_, new ResourceLocation("cravings:big_meal"));
    private static final String OWNER = "CookingCompatOwner";
    private static final String SPENT = "CookingCompatPlaced";
    private static final String BREW = "CookingCompatBrewCredits";
    private static final String PENDING = "CookingCompatPendingServings";
    private static final String POT = "CookingCompatPotServings";

    private Cooking() { }

    private static boolean eligible(ItemStack output) {
        return !output.m_41619_() && (output.m_204117_(REGULAR) || output.m_204117_(BIG));
    }

    public static float pointExperience(float original, Recipe<?> recipe, Level level) {
        if (recipe instanceof KettleRecipe brew) {
            for (Recipe<?> candidate : level.m_7465_().m_44051_()) {
                if (candidate instanceof KettlePouringRecipe pour
                        && pour.getFluid() == brew.getFluidOut().getFluid() && eligible(pour.getOutput()))
                    return CookingRules.pointExperience(original, true);
            }
            return original;
        }
        return CookingRules.pointExperience(original, eligible(recipe.m_8043_(level.m_9598_())));
    }

    public static boolean drink(String id) {
        return CookingRules.drink(id);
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
        FoodProperties balanced = CookingRules.food(original, id, plated);
        BALANCED.put(item, balanced);
        return balanced;
    }

    public static double targetLevels(int level, float fraction, double reward) {
        return CookingRules.targetLevels(level, fraction, reward);
    }

    public static void levels(Player player, double reward) {
        if (player == null || player.m_9236_().m_5776_() || player.m_7500_()) return;
        double target = targetLevels(player.f_36078_, player.f_36080_, reward);
        int level = (int) Math.floor(target);
        player.m_6749_(level - player.f_36078_);
        player.f_36080_ = (float) (target - level);
        // totalExperience is a lifetime counter; never reinterpret it as the current level.
    }

    public static void serving(ItemStack stack, Player player, int count) {
        if (count > 0 && eligible(stack))
            levels(player, 2.5D * count);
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
        if (!drink(id)) return;
        if (stack.getFoodProperties(player) == null) {
            player.m_36324_().m_38707_(2, saturation(id, 2, 0, false));
        }
        if (id.contains("strong_") || id.contains("honey")) {
            MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation("kubejs:liquid_nourishment"));
            if (effect != null) player.m_7292_(new MobEffectInstance(effect, 12000));
        }
    }

    public static float exhaustion(Player player, float amount) {
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation("kubejs:liquid_nourishment"));
        return CookingRules.exhaustion(amount, effect != null && player.m_21023_(effect));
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
        serving(output, player, output.m_41613_());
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
        if (context.m_43725_().m_8055_(context.m_8083_()).m_60734_() instanceof FeastBlock)
            levels(player, 5);
    }

    public static List<ItemStack> drops(List<ItemStack> drops, BlockState state) {
        if (state.m_60734_() instanceof FeastBlock)
            for (ItemStack stack : drops)
                if (stack.m_41720_() instanceof BlockItem item && item.m_40614_() instanceof FeastBlock)
                    stack.m_41784_().m_128379_(SPENT, true);
        return drops;
    }
}
