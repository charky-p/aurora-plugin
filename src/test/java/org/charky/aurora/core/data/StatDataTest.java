package org.charky.aurora.core.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StatDataTest {
    private static final StatData FORTUNE = new StatData("fortune", "Fortune", "☘", "#5DEB76", 0, "EMERALD");

    @Test
    void wholeValuesShowWithoutDecimalsAndOthersWithTheirs() {
        assertEquals("5", FORTUNE.format(5));
        assertEquals("1.15", FORTUNE.format(1.15));
        assertEquals("2.5", FORTUNE.format(2.5));
        assertEquals("7.46", FORTUNE.format(7.456));
    }

    @Test
    void aStatWithDecimalsAlwaysShowsThem() {
        StatData speed = new StatData("speed", "Speed", "➶", "#FFFFFF", 1, "SUGAR");
        assertEquals("3.0", speed.format(3));
        assertEquals("3.25", speed.format(3.25));
    }

    @Test
    void aLineIsTheSymbolNameAndValueInTheStatsColour() {
        assertEquals("<#5DEB76>☘ <gray>Fortune <#5DEB76>+1.15", FORTUNE.line(1.15));
    }
}
