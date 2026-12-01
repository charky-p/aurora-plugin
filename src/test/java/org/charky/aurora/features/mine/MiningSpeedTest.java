package org.charky.aurora.features.mine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiningSpeedTest {
    // 0.8s at the density, a quarter less a level past it, never under 0.1s
    @Test
    void fasterPastTheDensity() {
        int[] expected = {16, 12, 9, 7, 5, 4};
        for (int gap = 0; gap < expected.length; gap++) {
            assertEquals(expected[gap], MiningSpeed.ticks(10 + gap, 10), "gap " + gap);
        }
        assertEquals(2, MiningSpeed.ticks(18, 10));
        assertEquals(2, MiningSpeed.ticks(40, 10));
    }

    // Each level short doubles it, and four short can't mine at all
    @Test
    void slowerShortOfIt() {
        assertEquals(32, MiningSpeed.ticks(9, 10));
        assertEquals(64, MiningSpeed.ticks(8, 10));
        assertEquals(128, MiningSpeed.ticks(7, 10));
        assertTrue(MiningSpeed.canMine(7, 10));
        assertFalse(MiningSpeed.canMine(6, 10));
        assertTrue(MiningSpeed.belowDensity(9, 10));
        assertFalse(MiningSpeed.belowDensity(10, 10));
    }

    // The break speed makes vanilla (speed / hardness / 30 a tick) take exactly that many ticks
    @Test
    void scaleHitsTheTicks() {
        for (int ticks : new int[]{2, 5, 16, 128}) {
            double perTick = 8f * MiningSpeed.scale(8f, 3f, ticks) / 3f / 30;
            assertEquals(ticks, (int) Math.ceil(1 / perTick));
        }
    }
}
