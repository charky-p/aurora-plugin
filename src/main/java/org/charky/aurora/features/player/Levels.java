package org.charky.aurora.features.player;

// The level curve and what a level pays. Pure numbers, no Bukkit, so the pacing is
// tested directly.
//
// XP comes from mining and kills: every item a block drops gives the block's xp
// in blocks.csv, and a kill gives the mob's health. The curve is a soft quadratic,
// never exponential, so level 1000 can be reached in time: the next level needs
// 1 + SQUARE * L^3 / (L + EASE). Early on the L / (L + EASE) part keeps it gentle,
// levels 1 to 5 in about ten seconds, 5 to 10 in under a minute, 10 to 15 in about
// two; past that it is close to SQUARE * L^2. A new region opens every 50 levels
// (regions.csv), each band of 50 needing more XP than the last (10k for 0-50, 80k
// for 50-100, 230k for 100-150...), so a zone's XP per block has to rise with it
public final class Levels {
    static final double SQUARE = 0.3;
    static final double EASE = 5;
    // Coins for reaching a level: this many times the level
    static final int COINS_PER_LEVEL = 25;
    // Every level pays 1 Essence, plus 1 more for each ten levels reached, all times
    // ESSENCE_MULTIPLIER: levels 1 to 50 pay about 7,000 in all
    static final int LEVELS_PER_BONUS = 10;
    static final int ESSENCE_MULTIPLIER = 30;
    // A level that ends in 0 pays this many times over
    static final int MILESTONE_EVERY = 10;
    static final int MILESTONE_MULTIPLIER = 5;
    // And every hundredth pays this flat, the monumental ones
    static final int MONUMENT_EVERY = 100;
    static final int MONUMENT_ESSENCE = 15_000;

    private Levels() {
    }

    // Where a player stands after gaining XP, and what the levels gained paid
    public record Gain(int level, long xp, int levelsGained, int essence, long coins) {
    }

    // XP to go from this level to the next
    public static long xpForNext(int level) {
        if (level < 0) return 1L;
        double required = 1 + SQUARE * Math.pow(level, 3) / (level + EASE);
        return Math.max(1L, Math.round(required));
    }

    // Coins paid for reaching this level
    public static long coinsFor(int level) {
        return level <= 0 ? 0 : (long) COINS_PER_LEVEL * level;
    }

    // Essence paid for reaching this level
    public static int essenceFor(int level) {
        if (level <= 0) return 0;
        if (level % MONUMENT_EVERY == 0) return MONUMENT_ESSENCE;

        int base = (1 + level / LEVELS_PER_BONUS) * ESSENCE_MULTIPLIER;
        return level % MILESTONE_EVERY == 0 ? base * MILESTONE_MULTIPLIER : base;
    }

    public static boolean isMilestone(int level) {
        return level > 0 && level % MILESTONE_EVERY == 0;
    }

    // Adds XP to a level and the XP already into it, carrying over as many levels
    // as it covers
    public static Gain add(int level, long xp, long gained) {
        long total = xp + Math.max(0, gained);
        int levels = 0;
        int essence = 0;
        long coins = 0;

        while (total >= xpForNext(level)) {
            total -= xpForNext(level);
            level++;
            levels++;
            essence += essenceFor(level);
            coins += coinsFor(level);
        }
        return new Gain(level, total, levels, essence, coins);
    }

    // 0 to 1, how far through the current level, for the XP bar
    public static float progress(int level, long xp) {
        return (float) Math.clamp((double) xp / xpForNext(level), 0.0, 0.999);
    }
}
