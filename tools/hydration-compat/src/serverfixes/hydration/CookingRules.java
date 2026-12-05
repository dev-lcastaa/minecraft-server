package serverfixes.hydration;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

public final class CookingRules {
    private CookingRules() { }

    public static boolean drink(String id) {
        String name = id.substring(id.indexOf(':') + 1);
        return name.contains("juice") || name.endsWith("_tea") || name.contains("cider")
            || name.contains("coffee") || name.contains("hot_cocoa") || name.contains("matcha_latte")
            || name.equals("honey_bottle") || name.startsWith("thirst_nourished_");
    }

    /** Spiced/Sweetened drinks nourish for 1:30; Strong (honey) ones for 3:00. */
    public static int nourishmentTicks(String id) {
        if (!id.startsWith("kubejs:thirst_nourished_")) return 0;
        return id.contains("strong_") ? 3600 : 1800;
    }

    public static boolean monsterFood(String id, String tier) {
        return id.startsWith("dungeonsdelight:") && tier != null && tier.startsWith("tier_") && !drink(id);
    }

    public static float saturation(String id, int nutrition, float original, boolean plated) {
        if (drink(id)) return 0;
        if (id.equals("minecraft:cooked_beef") || id.equals("minecraft:bread")
                || id.equals("minecraft:baked_potato")) return 0.2F;
        if (id.startsWith("endersdelight:")) return Math.max(original + 0.4F, 1.2F);
        return plated && nutrition > 0 ? Math.max(original + 0.25F, 1.0F) : original;
    }

    public static int nutrition(String id, int original) {
        if (drink(id)) return 0;
        if (id.startsWith("endersdelight:")) return original + 2;
        return original;
    }

    public static FoodProperties food(FoodProperties original, String id, boolean plated) {
        if (id.equals("minecraft:honey_bottle")) return honeyFood(original);
        if (drink(id)) return drinkFood(original);
        int nutrition = nutrition(id, original.m_38744_());
        float saturation = saturation(id, nutrition, original.m_38745_(), plated);
        if (nutrition == original.m_38744_() && saturation == original.m_38745_()) return original;
        return build(original, nutrition, saturation, null);
    }

    public static FoodProperties drinkFood(FoodProperties original) {
        if (original == null) return null;
        return build(original, 0, 0, null);
    }

    public static FoodProperties honeyFood(FoodProperties original) {
        if (original == null) return null;
        int nutrition = original.m_38744_();
        if (nutrition <= 0) throw new IllegalArgumentException("Honey bottle must restore hunger");
        return build(original, nutrition, 1.0F / nutrition, null);
    }

    public static FoodProperties rebalancedFood(FoodProperties original, int nutrition,
                                                 float effectiveSaturation, MobEffect hunger) {
        // Vanilla restores nutrition * modifier * 2 saturation.
        float saturationModifier = effectiveSaturation / (2F * nutrition);
        if (nutrition == original.m_38744_() && saturationModifier == original.m_38745_()
                && hunger == null) return original;
        return build(original, nutrition, saturationModifier,
            hunger == null ? null : new MobEffectInstance(hunger, 600));
    }

    public static FoodProperties withHunger(FoodProperties original, MobEffect hunger) {
        if (hunger == null || original.m_38749_().stream()
                .anyMatch(pair -> pair.getFirst().m_19544_() == hunger)) return original;
        return build(original, original.m_38744_(), original.m_38745_(),
            new MobEffectInstance(hunger, 600));
    }

    public static void cakeBite(net.minecraft.world.food.FoodData foodData, int nutrition,
                                float saturationModifier) {
        // A cake bite is a Tier 1 serving: 2 hunger and 1.5 effective saturation.
        foodData.m_38707_(2, 0.375F);
    }

    private static FoodProperties build(FoodProperties original, int nutrition, float saturation,
                                        MobEffectInstance addedEffect) {
        FoodProperties.Builder builder = new FoodProperties.Builder().m_38760_(nutrition).m_38758_(saturation);
        if (original.m_38746_()) builder.m_38757_();
        if (original.m_38747_()) builder.m_38765_();
        if (original.m_38748_()) builder.m_38766_();
        original.m_38749_().forEach(pair -> builder.m_38762_(pair.getFirst(), pair.getSecond()));
        if (addedEffect != null) builder.m_38762_(addedEffect, 0.8F);
        return builder.m_38767_();
    }

    public static float pointExperience(float original, boolean servingRewardEligible) {
        return servingRewardEligible ? 0 : original;
    }

    public static void grantCredits(CompoundTag ledger, String item, int produced, boolean success) {
        if (success && produced > 0) ledger.m_128405_(item, ledger.m_128451_(item) + produced);
    }

    public static int claimCredits(CompoundTag ledger, String item, int requested) {
        int available = Math.max(0, ledger.m_128451_(item));
        int count = Math.min(available, Math.max(0, requested));
        ledger.m_128405_(item, available - count);
        return count;
    }

    public static int pourCredits(int brewedVolume, int drained, int outputCount) {
        return drained > 0 && brewedVolume >= drained ? Math.max(0, outputCount) : 0;
    }

    public static int claimExperience(CompoundTag ledger, int count, boolean bigMeal) {
        return claimExperience(ledger, count, bigMeal ? 70 : 35);
    }

    public static int servingExperienceHundredths(Float tierExperience, boolean bigMeal, boolean drink) {
        if (tierExperience != null) return Math.round(tierExperience * 100);
        if (!drink) return 0;
        return bigMeal ? 70 : 35;
    }

    public static int claimExperience(CompoundTag ledger, int count, int experienceHundredths) {
        // Store hundredths of a point so repeated fractional rewards stay exact.
        int total = ledger.m_128451_("CookingCompatExperience") + count * experienceHundredths;
        ledger.m_128405_("CookingCompatExperience", total % 100);
        return total / 100;
    }

    public static float thirstExhaustion(float amount, boolean nourished) {
        return nourished ? 0 : amount;
    }

    public static boolean dirtyWater(CompoundTag tag) {
        return tag != null && tag.m_128425_("Purity", Tag.f_178196_) && tag.m_128451_("Purity") == 0;
    }

    public static float thirstEffectExhaustion(int amplifier) {
        return amplifier < 0 ? 0 : 0.005F * (amplifier + 1);
    }

    public static float thirstHungerEffectExhaustion(boolean nourished) {
        return nourished ? 0 : 0.005F;
    }
}
