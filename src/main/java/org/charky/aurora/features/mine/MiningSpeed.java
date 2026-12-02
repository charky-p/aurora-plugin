package org.charky.aurora.features.mine;

// How long a block takes to break, from the tool's Efficiency against the block's
// density (the gap), the same for every block whatever it looks like. At the density
// it takes AT_DENSITY ticks (0.8s), each level past it a quarter less (0.6s, 0.45s,
// 0.35s ...), never under FASTEST (0.1s). Each level short of it doubles the time
// (1.6s, 3.2s, 6.4s) and mines with no Fortune; more than MAX_SHORT short can't mine.
// Efficiency comes in halves (a tool level is +0.5), so the gap may be one too
public final class MiningSpeed {
    static final int AT_DENSITY = 16;
    static final double PER_LEVEL = 0.75;
    static final int FASTEST = 2;
    public static final int MAX_SHORT = 3;

    private MiningSpeed() {
    }

    public static boolean canMine(double efficiency, int density) {
        return efficiency - density >= -MAX_SHORT;
    }

    // Short of the density: slow, and only the block's base drops
    public static boolean belowDensity(double efficiency, int density) {
        return efficiency < density;
    }

    // Ticks to break a block, for a tool that can mine it
    public static int ticks(double efficiency, int density) {
        double gap = efficiency - density;
        if (gap < 0) return (int) Math.round(AT_DENSITY * Math.pow(2, Math.min(-gap, MAX_SHORT)));
        return Math.max(FASTEST, (int) Math.round(AT_DENSITY * Math.pow(PER_LEVEL, gap)));
    }

    // The same with a Haste booster on: haste is how many times faster (1 for none), never
    // under a tick. It speeds mining up but never lets a tool mine what it couldn't
    public static int ticks(double efficiency, int density, double haste) {
        return Math.max(1, (int) Math.round(ticks(efficiency, density) / Math.max(1.0, haste)));
    }

    // The player's block break speed that makes vanilla break a block of this hardness,
    // with a tool of this speed, in this many ticks. Vanilla adds speed / hardness / 30
    // a tick and breaks at 1, so aiming at half a tick less never rounds a tick over
    public static double scale(float toolSpeed, float hardness, int ticks) {
        return 30.0 * hardness / ((ticks - 0.5) * toolSpeed);
    }
}
