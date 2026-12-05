import serverfixes.hydration.CookingRules;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

class CookingRewardsTest {
    private static final class TestEffect extends MobEffect {
        TestEffect() { super(MobEffectCategory.HARMFUL, 0); }
    }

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
        CompoundTag tierXp = new CompoundTag();
        int tierPoints = 0;
        for (int i = 0; i < 4; i++) tierPoints += CookingRules.claimExperience(tierXp, 1, 25);
        close(1, tierPoints);
        close(0, tierXp.m_128451_("CookingCompatExperience"));
        float[] tierRewards = {0.25F, 0.75F, 1.25F, 1.75F};
        for (int i = 0; i < tierRewards.length; i++) {
            int hundredths = CookingRules.servingExperienceHundredths(tierRewards[i], false, false);
            close(tierRewards[i] * 100, hundredths);
            close(i * 2 + 1, CookingRules.claimExperience(new CompoundTag(), 4, hundredths));
        }
        close(35, CookingRules.servingExperienceHundredths(null, false, true));
        close(70, CookingRules.servingExperienceHundredths(null, true, true));
        close(0, CookingRules.servingExperienceHundredths(null, false, false));
        for (String name : new String[]{"cooked_beef", "bread", "baked_potato"})
            close(0.2, CookingRules.saturation("minecraft:" + name, 8, 0.8F, false));
        close(1.2, CookingRules.saturation("endersdelight:uncanny_cookies", 2, 0.1F, false));
        close(0, CookingRules.saturation("endersdelight:chorus_juice", 4, 1.0F, false));
        close(0, CookingRules.saturation("festive_delight:christmas_tea", 2, 0, false));
        close(0, CookingRules.saturation("farmersrespite:strong_black_tea", 2, 0, false));
        close(1.05, CookingRules.saturation("farmersdelight:roast_chicken", 10, 0.8F, true));
        close(0.6, CookingRules.saturation("minecraft:apple", 4, 0.6F, false));
        FoodProperties tierOne = CookingRules.rebalancedFood(
            new FoodProperties.Builder().m_38760_(8).m_38758_(0.8F).m_38767_(), 2, 1.5F, null);
        close(2, tierOne.m_38744_());
        close(0.375, tierOne.m_38745_());
        FoodData tierMeter = new FoodData();
        tierMeter.m_38705_(10);
        tierMeter.m_38717_(0);
        tierMeter.m_38707_(tierOne.m_38744_(), tierOne.m_38745_());
        close(1.5, tierMeter.m_38722_());
        FoodProperties tierThree = CookingRules.rebalancedFood(
            new FoodProperties.Builder().m_38760_(6).m_38758_(0.6F).m_38767_(), 8, 8.5F, null);
        tierMeter.m_38717_(0);
        tierMeter.m_38707_(tierThree.m_38744_(), tierThree.m_38745_());
        close(8.5, tierMeter.m_38722_());
        FoodProperties monsterRebalanced = CookingRules.withHunger(
            tierOne, new TestEffect());
        if (monsterRebalanced.m_38749_().size() != 1)
            throw new AssertionError("Monster food needs one Hunger effect");
        close(0.8, monsterRebalanced.m_38749_().get(0).getSecond());
        if (!CookingRules.monsterFood("dungeonsdelight:spider_meat", "tier_1")
                || CookingRules.monsterFood("dungeonsdelight:ghastly_spirits", "drink")
                || CookingRules.monsterFood("dungeonsdelight:logo_item", "excluded")
                || CookingRules.monsterFood("farmersdelight:rotten_tomatoes", "tier_1"))
            throw new AssertionError("Monster food effect scope changed");
        FoodData cakeMeter = new FoodData();
        cakeMeter.m_38705_(10);
        cakeMeter.m_38717_(0);
        CookingRules.cakeBite(cakeMeter, 2, 0.1F);
        close(12, cakeMeter.m_38702_());
        close(1.5, cakeMeter.m_38722_());
        close(0, CookingRules.thirstExhaustion(4, true));
        close(4.0, CookingRules.thirstExhaustion(4, false));
        CompoundTag water = new CompoundTag();
        water.m_128359_("Potion", "minecraft:water");
        if (CookingRules.dirtyWater(water))
            throw new AssertionError("A water potion without a purity tag should not cause Thirst");
        water.m_128405_("Purity", 0);
        if (!CookingRules.dirtyWater(water))
            throw new AssertionError("Dirty water should cause Thirst");
        water.m_128405_("Purity", 1);
        if (CookingRules.dirtyWater(water))
            throw new AssertionError("Slightly dirty water should not cause Thirst");
        close(0, CookingRules.thirstEffectExhaustion(-1));
        close(0.005, CookingRules.thirstEffectExhaustion(0));
        close(0.01, CookingRules.thirstEffectExhaustion(1));
        close(0, CookingRules.thirstHungerEffectExhaustion(true));
        close(0.005, CookingRules.thirstHungerEffectExhaustion(false));
        if (CookingRules.drink("endersdelight:steak_fries")) throw new AssertionError("steak is not tea");
        consume("endersdelight:uncanny_cookies", 2, 0.1F, false, 14, 9.6F);
        consume("endersdelight:chorus_juice", 0, 0.0F, false, 10, 0);
        consume("endersdelight:amberveiled_curry", 10, 0.8F, true, 20, 20);
        consume("festive_delight:christmas_tea", 0, 0.0F, false, 10, 0);
        consume("unusualend:chorus_tea", 0, 1.25F, false, 10, 0);
        consume("farmersrespite:strong_black_tea", 0, 0.0F, false, 10, 0);
        consume("kubejs:thirst_nourished_farmersrespite_green_tea", 0, 0.0F, false, 10, 0);
        close(0, CookingRules.nourishmentTicks("farmersrespite:strong_green_tea"));
        close(1800, CookingRules.nourishmentTicks("kubejs:thirst_nourished_farmersrespite_green_tea"));
        close(3600, CookingRules.nourishmentTicks("kubejs:thirst_nourished_farmersrespite_strong_green_tea"));
        close(3600, CookingRules.nourishmentTicks("kubejs:thirst_nourished_strong_farmersrespite_dandelion_tea"));
        consume("minecraft:honey_bottle", 6, 0.1F, false, 16, 2);
        consume("minecraft:bread", 5, 0.6F, false, 15, 2);
        consume("minecraft:cooked_beef", 8, 0.8F, false, 18, 3.2F);
        close(0.35, CookingRules.pointExperience(0.35F, false));
        close(0, CookingRules.pointExperience(0.35F, true));
        for (String id : args) consume(id, 0, 0, false, 10, 0);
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
