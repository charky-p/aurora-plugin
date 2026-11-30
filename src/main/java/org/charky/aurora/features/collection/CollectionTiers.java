package org.charky.aurora.features.collection;

// What a collection pays and when. Every resource has five tiers, counted on every
// one of it a player has ever gathered. How many a tier needs depends on the
// resource: its base, the collection column of resources.csv, is the first tier and
// the rest are multiples of it. A base is small for mob drops, a kill is far more
// work than a block, and grows with every mine. Pure numbers, tested directly
public final class CollectionTiers {
    static final int[] MULTIPLIERS = {1, 4, 15, 50, 200};
    // Essence for each tier, never more than 50: Essence is rare
    static final int[] REWARDS = {1, 3, 10, 25, 50};
    private static final String[] NUMERALS = {"I", "II", "III", "IV", "V"};

    private CollectionTiers() {
    }

    public static int count() {
        return MULTIPLIERS.length;
    }

    // The total a tier needs, tiers are 1 to count(). The base is already a clean number,
    // the multiples of it are rounded to the nearest clean one: 48 x 15 is 750, not 720
    public static long threshold(long base, int tier) {
        long exact = base * MULTIPLIERS[tier - 1];
        return tier == 1 ? exact : nearestNice(exact);
    }

    // The same steps as nice_round in scripts/price_calculator.py, keep the two alike
    private static final long[] SMALL_STEPS = {1, 2, 3, 4, 8, 12, 16, 20, 24, 32, 40, 48, 64, 80, 100};
    private static final double[] MANTISSA_STEPS = {1.0, 1.2, 1.5, 1.6, 2.0, 2.5, 3.0, 3.2, 4.0, 4.8, 5.0, 6.0, 6.4, 7.5, 8.0, 10.0};

    static long nearestNice(long n) {
        if (n <= 1) return 1;
        long below = 1, above = 1;
        if (n <= 100) {
            for (long step : SMALL_STEPS) {
                if (step <= n) below = step;
                if (step >= n) {
                    above = step;
                    break;
                }
            }
        } else {
            long magnitude = (long) Math.pow(10, Math.floor(Math.log10(n)));
            for (double step : MANTISSA_STEPS) {
                long value = Math.round(step * magnitude);
                if (value <= n) below = value;
                if (value >= n) {
                    above = value;
                    break;
                }
            }
        }
        return n - below <= above - n ? below : above;
    }

    // How many tiers this total has reached, 0 to count()
    public static int tier(long base, long amount) {
        int tier = 0;
        while (tier < count() && amount >= threshold(base, tier + 1)) tier++;
        return tier;
    }

    // Essence for every tier passed going from one total to another
    public static int reward(long base, long before, long after) {
        int essence = 0;
        for (int tier = tier(base, before); tier < tier(base, after); tier++) {
            essence += REWARDS[tier];
        }
        return essence;
    }

    // The total the next tier needs, -1 once every tier is reached
    public static long nextThreshold(long base, long amount) {
        int tier = tier(base, amount);
        return tier >= count() ? -1 : threshold(base, tier + 1);
    }

    // Essence the next tier pays, 0 once every tier is reached
    public static int nextReward(long base, long amount) {
        int tier = tier(base, amount);
        return tier >= count() ? 0 : REWARDS[tier];
    }

    // "II" for tier 2, empty for tier 0
    public static String numeral(int tier) {
        return tier <= 0 ? "" : NUMERALS[Math.min(tier, NUMERALS.length) - 1];
    }
}
