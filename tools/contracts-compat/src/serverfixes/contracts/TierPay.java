package serverfixes.contracts;

/** What a contract pays for the food tiers it asks for. Plain numbers, so it can be tested alone. */
public final class TierPay {
    /** Emerald and XP multiplier for tiers 1-4; a tier 4 dish takes far longer to make than a tier 1. */
    private static final double[] FACTOR = {1.25, 2.0, 3.0, 4.0};

    private TierPay() { }

    /** The multiplier for a contract, averaged over its lines by what each is worth. */
    public static double factor(int[] tiers, double[] worths) {
        double total = 0, weighted = 0;
        for (int i = 0; i < tiers.length; i++) {
            total += worths[i];
            weighted += worths[i] * FACTOR[tiers[i] - 1];
        }
        return total <= 0 ? FACTOR[0] : weighted / total;
    }

    /** Diamonds for tier 3 and 4 work, from the emeralds the contract paid before the multiplier. */
    public static int diamonds(int highestTier, int baseEmeralds) {
        if (highestTier == 4) return Math.max(2, Math.min(8, Math.round(baseEmeralds / 6.0F)));
        if (highestTier == 3) return Math.max(1, Math.min(4, Math.round(baseEmeralds / 12.0F)));
        return 0;
    }

    /** Bottles o' enchanting for tier 2 work. */
    public static int experienceBottles(int highestTier, int baseEmeralds) {
        return highestTier == 2 ? Math.max(4, Math.min(32, Math.round(baseEmeralds / 2.0F))) : 0;
    }
}
