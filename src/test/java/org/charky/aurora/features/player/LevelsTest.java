package org.charky.aurora.features.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelsTest {
    // XP from level 0 up to a level
    private static long totalXp(int level) {
        long total = 0;
        for (int i = 0; i < level; i++) total += Levels.xpForNext(i);
        return total;
    }

    @Test
    void theFirstLevelNeedsOneXpAndNoLevelNeedsLessThanTheLast() {
        assertEquals(1, Levels.xpForNext(0));
        for (int level = 0; level < 1000; level++) {
            assertTrue(Levels.xpForNext(level + 1) >= Levels.xpForNext(level));
        }
    }

    // The pace that was chosen. A new player mines about one cobblestone every two
    // seconds, one XP each, and is at two or three XP a second by the Coal Seam:
    // levels 1 to 5 in about ten seconds, 5 to 10 in under a minute, 10 to 15 in
    // about two minutes
    @Test
    void theFirstLevelsFlyBy() {
        assertTrue(totalXp(5) <= 10);
        long toTen = totalXp(10) - totalXp(5);
        assertTrue(toTen >= 20 && toTen <= 60);
        long toFifteen = totalXp(15) - totalXp(10);
        assertTrue(toFifteen >= 150 && toFifteen <= 300);
    }

    // Past the first levels the curve is close to a square, never exponential: each
    // band of 50 levels (a region) needs more than the last, but level 1000 stays in
    // reach, under 150 times what level 100 takes
    @Test
    void laterLevelsGrowLikeASquare() {
        double ratio = (double) Levels.xpForNext(400) / Levels.xpForNext(200);
        assertEquals(4.0, ratio, 0.1);
        long fifty = totalXp(50);
        assertTrue(fifty >= 8_000 && fifty <= 15_000, "got " + fifty);
        assertTrue(totalXp(100) - fifty > fifty);
        assertTrue(totalXp(1000) < totalXp(100) * 1_500L);
    }

    @Test
    void everyLevelPaysCoins() {
        assertEquals(Levels.coinsFor(1) + Levels.coinsFor(2) + Levels.coinsFor(3), Levels.add(0, 0, totalXp(3)).coins(), 1e-9);
        assertEquals(0, Levels.coinsFor(0));
    }

    @Test
    void xpBelowTheNextLevelOnlyFillsTheBar() {
        long needed = Levels.xpForNext(10);
        Levels.Gain gain = Levels.add(10, 1, needed - 2);

        assertEquals(10, gain.level());
        assertEquals(needed - 1, gain.xp());
        assertEquals(0, gain.levelsGained());
        assertEquals(0, gain.essence());
    }

    @Test
    void reachingTheNextLevelKeepsWhatIsLeftOver() {
        long needed = Levels.xpForNext(10);
        Levels.Gain gain = Levels.add(10, 1, needed + 1);

        assertEquals(11, gain.level());
        assertEquals(2, gain.xp());
        assertEquals(1, gain.levelsGained());
        assertEquals(Levels.essenceFor(11), gain.essence());
    }

    // A boss kill can be worth several levels at once
    @Test
    void oneBigGainCanCoverSeveralLevels() {
        Levels.Gain gain = Levels.add(0, 0, totalXp(3) + 1);

        assertEquals(3, gain.level());
        assertEquals(1, gain.xp());
        assertEquals(3, gain.levelsGained());
        assertEquals(Levels.essenceFor(1) + Levels.essenceFor(2) + Levels.essenceFor(3), gain.essence());
    }

    // Essence is rare: 1 a level, 10 on every tenth, the most, 50, on every hundredth
    @Test
    void levelsPayLittleEssenceAndNeverMoreThanFifty() {
        for (int level = 1; level <= 1000; level++) {
            int essence = Levels.essenceFor(level);
            assertTrue(essence >= 1 && essence <= 50, "level " + level);
        }
        assertEquals(Levels.MONUMENT_ESSENCE, Levels.essenceFor(100));
        assertEquals(Levels.MILESTONE_ESSENCE, Levels.essenceFor(30));
        assertEquals(1, Levels.essenceFor(31));
        assertFalse(Levels.isMilestone(Levels.MILESTONE_EVERY + 1));
    }

    // About half of the 200 Essence a player has at the end of Origin Isles
    @Test
    void levelsToFiftyPayAboutAHundredEssence() {
        int essence = 0;
        for (int level = 1; level <= 50; level++) essence += Levels.essenceFor(level);
        assertEquals(95, essence);
    }

    @Test
    void theBarNeverReadsFull() {
        long needed = Levels.xpForNext(10);
        assertEquals(0f, Levels.progress(4, 0));
        assertEquals(0.5f, Levels.progress(10, needed / 2), 0.05f);
        assertTrue(Levels.progress(10, needed) < 1f);
    }
}