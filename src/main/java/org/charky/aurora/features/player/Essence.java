package org.charky.aurora.features.player;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.entity.Player;
import org.charky.aurora.common.util.TextUtils;

import java.util.concurrent.ThreadLocalRandom;

// One Essence roll for both mining and mob kills, so Luck means the same on a
// pickaxe and a sword. The chance is always 0.1%. Luck is how much it pays: 1-3
// Essence, times 1 + Luck
public final class Essence {
    private static final double CHANCE = 0.001;
    private static final int MIN_AMOUNT = 1;
    private static final int MAX_AMOUNT = 3;

    private Essence() {
    }

    // What a find of base Essence pays with this much Luck
    static int amount(int base, int luck) {
        return base * (1 + Math.max(0, luck));
    }

    public static boolean roll(Player player, int luck, PlayerManager players) {
        return roll(player, luck, 0, players);
    }

    public static boolean roll(Player player, int luck, double essenceBoost, PlayerManager players) {
        return roll(player, luck, essenceBoost, 1.0, players);
    }

    // essenceBoost is % more (pets, a personal booster), multiplier a global booster's
    public static boolean roll(Player player, int luck, double essenceBoost, double multiplier, PlayerManager players) {
        if (Math.random() >= CHANCE) return false;

        int raw = amount(ThreadLocalRandom.current().nextInt(MIN_AMOUNT, MAX_AMOUNT + 1), luck);
        int found = Math.max(1, (int) Math.round(raw * (1.0 + Math.max(0.0, essenceBoost) / 100.0) * Math.max(1.0, multiplier)));
        players.addEssence(player, found);
        Metrics.essence(player, found, "found");
        Metrics.event(player, "essence_found", Metrics.kv("amount", found, "luck", luck));
        TextUtils.send(player, "<gradient:#7F7FD5:#91EAE4><b>RARE!</b></gradient> <gray>You found <dark_aqua>" + found + " Essence<gray>!");
        return true;
    }
}
