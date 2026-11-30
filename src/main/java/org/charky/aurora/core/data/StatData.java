package org.charky.aurora.core.data;

import java.math.BigDecimal;
import java.math.RoundingMode;

// A stat from stats.csv: what items, pets and boosts give instead of enchants.
// An item shows it as "☘ Fortune +5" in the stat's colour
public record StatData(String id, String name, String symbol, String colour, int decimals, String icon) {
    // "☘ Fortune", in its colour
    public String label() {
        return "<" + colour + ">" + symbol + " " + name;
    }

    // "☘ Fortune +5": the symbol in its colour, the name gray, the value in its colour
    public String line(double value) {
        return "<" + colour + ">" + symbol + " <gray>" + name + " <" + colour + ">+" + format(value);
    }

    // At least the stat's decimals, more only for a value that has them: 5, 1.15, 2.5
    public String format(double value) {
        BigDecimal shown = BigDecimal.valueOf(value).setScale(Math.max(decimals, 2), RoundingMode.HALF_UP).stripTrailingZeros();
        if (shown.scale() < decimals) shown = shown.setScale(decimals, RoundingMode.HALF_UP);
        return shown.scale() <= 0 ? shown.toBigInteger().toString() : shown.toPlainString();
    }
}
