package serverfixes.hydration;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.nbt.CompoundTag;

public final class CookingRules {
    private CookingRules() { }

    public static boolean drink(String id) {
        String name = id.substring(id.indexOf(':') + 1);
        return name.contains("juice") || name.endsWith("_tea") || name.contains("cider")
            || name.contains("coffee") || name.contains("hot_cocoa") || name.equals("honey_bottle");
    }

    public static float saturation(String id, int nutrition, float original, boolean plated) {
        if (id.equals("minecraft:cooked_beef") || id.equals("minecraft:bread")
                || id.equals("minecraft:baked_potato")) return 0.2F;
        if (id.startsWith("endersdelight:")) return Math.max(original + 0.4F, 1.2F);
        if (drink(id)) return Math.max(original, id.contains("strong_") || id.contains("honey") ? 2.0F : 1.25F);
        return plated && nutrition > 0 ? Math.max(original + 0.25F, 1.0F) : original;
    }

    public static int nutrition(String id, int original) {
        if (id.startsWith("endersdelight:")) return original + 2;
        return drink(id) ? Math.max(original, 2) : original;
    }

    public static FoodProperties food(FoodProperties original, String id, boolean plated) {
        int nutrition = nutrition(id, original.m_38744_());
        float saturation = saturation(id, nutrition, original.m_38745_(), plated);
        if (nutrition == original.m_38744_() && saturation == original.m_38745_()) return original;
        FoodProperties.Builder builder = new FoodProperties.Builder().m_38760_(nutrition).m_38758_(saturation);
        if (original.m_38746_()) builder.m_38757_();
        if (original.m_38747_()) builder.m_38765_();
        if (original.m_38748_()) builder.m_38766_();
        original.m_38749_().forEach(pair -> builder.m_38762_(pair.getFirst(), pair.getSecond()));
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
        // Store hundredths of a point so repeated fractional rewards stay exact.
        int total = ledger.m_128451_("CookingCompatExperience") + count * (bigMeal ? 70 : 35);
        ledger.m_128405_("CookingCompatExperience", total % 100);
        return total / 100;
    }

    public static float exhaustion(float amount, boolean nourished) {
        return nourished ? amount * 0.25F : amount;
    }
}
