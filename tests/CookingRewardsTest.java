import serverfixes.hydration.CookingRules;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.nbt.CompoundTag;

class CookingRewardsTest {
    static void close(double expected, double actual) {
        if (Math.abs(expected - actual) > 0.000001) throw new AssertionError(expected + " != " + actual);
    }
    static void consume(String id, int originalNutrition, float originalSaturation,
                        boolean plated, int expectedHunger, float expectedSaturation) {
        FoodProperties food = CookingRules.food(new FoodProperties.Builder()
            .m_38760_(originalNutrition).m_38758_(originalSaturation).m_38767_(), id, plated);
        FoodData meter = new FoodData();
        meter.m_38705_(10);
        meter.m_38717_(0);
        meter.m_38707_(food.m_38744_(), food.m_38745_());
        close(expectedHunger, meter.m_38702_());
        close(expectedSaturation, meter.m_38722_());
    }
    public static void main(String[] args) {
        CompoundTag xp = new CompoundTag();
        close(0, CookingRules.claimExperience(xp, 1, false));
        close(0, CookingRules.claimExperience(xp, 1, false));
        xp = xp.m_6426_(); // Fractional credit survives saving/loading.
        close(1, CookingRules.claimExperience(xp, 1, false));
        close(0, CookingRules.claimExperience(xp, 1, true));
        close(1, CookingRules.claimExperience(xp, 1, true));
        close(7, CookingRules.claimExperience(new CompoundTag(), 20, false));
        close(7, CookingRules.claimExperience(new CompoundTag(), 10, true));
        CompoundTag singles = new CompoundTag();
        int points = 0;
        for (int i = 0; i < 20; i++) points += CookingRules.claimExperience(singles, 1, false);
        close(7, points);
        close(0, singles.m_128451_("CookingCompatExperience"));
        for (String name : new String[]{"cooked_beef", "bread", "baked_potato"})
            close(0.2, CookingRules.saturation("minecraft:" + name, 8, 0.8F, false));
        close(1.2, CookingRules.saturation("endersdelight:uncanny_cookies", 2, 0.1F, false));
        close(1.4, CookingRules.saturation("endersdelight:chorus_juice", 4, 1.0F, false));
        close(1.25, CookingRules.saturation("festive_delight:christmas_tea", 2, 0, false));
        close(2.0, CookingRules.saturation("farmersrespite:strong_black_tea", 2, 0, false));
        close(1.05, CookingRules.saturation("farmersdelight:roast_chicken", 10, 0.8F, true));
        close(0.6, CookingRules.saturation("minecraft:apple", 4, 0.6F, false));
        close(1.0, CookingRules.exhaustion(4, true));
        close(4.0, CookingRules.exhaustion(4, false));
        if (CookingRules.drink("endersdelight:steak_fries")) throw new AssertionError("steak is not tea");
        consume("endersdelight:uncanny_cookies", 2, 0.1F, false, 14, 9.6F);
        consume("endersdelight:chorus_juice", 0, 0.0F, false, 12, 4.8F);
        consume("endersdelight:amberveiled_curry", 10, 0.8F, true, 20, 20);
        consume("festive_delight:christmas_tea", 0, 0.0F, false, 12, 5);
        consume("unusualend:chorus_tea", 0, 1.25F, false, 12, 5);
        consume("farmersrespite:strong_black_tea", 0, 0.0F, false, 12, 8);
        consume("minecraft:bread", 5, 0.6F, false, 15, 2);
        consume("minecraft:cooked_beef", 8, 0.8F, false, 18, 3.2F);
        close(0.35, CookingRules.pointExperience(0.35F, false));
        close(0, CookingRules.pointExperience(0.35F, true));
        for (String id : args) {
            float expected = id.startsWith("endersdelight:") ? 4.8F : id.contains("strong_") ? 8 : 5;
            consume(id, 0, 0, false, 12, expected);
        }
        CompoundTag ledger = new CompoundTag();
        String meal = "farmersdelight:beef_stew";
        close(0, CookingRules.claimCredits(ledger, meal, 4)); // Prefilled meals have no production credit.
        CookingRules.grantCredits(ledger, meal, 4, false);
        close(0, CookingRules.claimCredits(ledger, meal, 4)); // Interrupted cooking is not production.
        CookingRules.grantCredits(ledger, meal, 4, true);
        close(1, CookingRules.claimCredits(ledger, meal, 1));
        CompoundTag movedPot = ledger.m_6426_();
        close(3, CookingRules.claimCredits(movedPot, meal, 10));
        close(0, CookingRules.claimCredits(movedPot, meal, 4)); // Reinsert/extract cannot recreate credit.
        close(0, CookingRules.claimCredits(movedPot, "farmersdelight:chicken_soup", 1));
        close(4, CookingRules.pourCredits(1000, 1000, 4));
        close(0, CookingRules.pourCredits(0, -1000, 4)); // Refill from prepared bottles is not brewing.
        close(0, CookingRules.pourCredits(0, 1000, 4)); // Extracting those bottles again grants no XP.
        close(0, CookingRules.pourCredits(1000, 0, 4)); // Failed/no-op pouring grants no credit.
    }
}
