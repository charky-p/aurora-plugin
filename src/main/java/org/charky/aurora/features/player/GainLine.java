package org.charky.aurora.features.player;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.loot.MenuItem;
import org.charky.aurora.common.util.TextUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// What a block or kill just gave, on the action bar: "+12 XP | +12 ⛃ | 3 Coal".
// Mining fast, the numbers add up instead of flickering: everything gained within
// WINDOW_MS of the last gain is one tally, and a new item starts its count again
final class GainLine {
    static final long WINDOW_MS = 1_500;

    private record Tally(long xp, long coins, String item, Component name, Material material, long amount, long at) {
    }

    private final Map<UUID, Tally> tallies = new HashMap<>();

    void show(Player player, long xp, long coins, List<MenuItem> drops) {
        long now = System.currentTimeMillis();
        Tally last = tallies.get(player.getUniqueId());
        if (last != null && now - last.at() > WINDOW_MS) last = null;

        MenuItem drop = drops.isEmpty() ? null : drops.getLast();
        String item = drop == null ? last == null ? null : last.item() : drop.getId();
        Component name = drop == null ? last == null ? null : last.name() : drop.getItem().effectiveName();
        Material material = drop == null ? last == null ? null : last.material() : drop.getItem().getType();
        long gained = drops.stream().filter(d -> d.getId().equals(item)).mapToLong(MenuItem::getAmount).sum();
        long amount = (last != null && item != null && item.equals(last.item()) ? last.amount() : 0) + gained;

        Tally tally = new Tally((last == null ? 0 : last.xp()) + xp, (last == null ? 0 : last.coins()) + coins,
                item, name, material, amount, now);
        tallies.put(player.getUniqueId(), tally);
        player.sendActionBar(line(tally));
    }

    void forget(UUID uuid) {
        tallies.remove(uuid);
    }

    private static Component line(Tally tally) {
        Component line = Component.empty();
        boolean first = true;
        if (tally.xp() > 0) {
            line = line.append(TextUtils.parse("<#B8F26B>+" + String.format("%,d", tally.xp()) + " XP"));
            first = false;
        }
        if (tally.coins() > 0) {
            line = line.append(TextUtils.parse((first ? "" : " <dark_gray>| ") + "<#FFD84D>+" + String.format("%,d", tally.coins()) + " ⛃"));
            first = false;
        }
        if (tally.name() != null && tally.amount() > 0) {
            line = line.append(TextUtils.parse((first ? "" : " <dark_gray>| ") + "<white>" + String.format("%,d", tally.amount()) + " "));
            // The item's own picture before its name
            Component icon = Style.icon(tally.material());
            if (icon != null) line = line.append(icon).append(Component.space());
            line = line.append(tally.name());
        }
        return line;
    }
}
