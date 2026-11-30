package org.charky.aurora.features.mine;

import org.bukkit.entity.Player;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.util.TextUtils;

import java.util.concurrent.ThreadLocalRandom;

// Luck, a tool's Coin stat: each point is a CHANCE_PER_POINT chance that a mined block
// pays its Coins MULTIPLIER times over, a "lucky" block
public final class Lucky {
    static final double CHANCE_PER_POINT = 0.01;
    public static final double MULTIPLIER = 10;

    private Lucky() {
    }

    public static boolean roll(int luck) {
        return luck > 0 && ThreadLocalRandom.current().nextDouble() < chance(luck);
    }

    static double chance(int luck) {
        return Math.min(1, Math.max(0, luck) * CHANCE_PER_POINT);
    }

    public static void show(Player player) {
        player.sendMessage(TextUtils.parse("<#FFD84D><b>LUCKY!</b> <gray>That block paid <white>x" + (int) MULTIPLIER + " <gray>Coins"));
        Sounds.SUCCESS.play(player);
    }
}
