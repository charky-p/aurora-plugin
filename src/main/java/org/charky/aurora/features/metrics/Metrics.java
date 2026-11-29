package org.charky.aurora.features.metrics;

import org.bukkit.entity.Player;
import org.charky.aurora.core.database.MetricStore;

import java.util.StringJoiner;
import java.util.UUID;

// One door to the play metrics from anywhere in the game, so a system records what
// happened without being handed the MetricsManager. Does nothing until the manager is
// set (tests, startup). Details are key=value pairs, space separated: kv("tool", "pick",
// "level", 3) makes "tool=pick level=3"
public final class Metrics {
    private static MetricsManager manager;

    private Metrics() {
    }

    public static void set(MetricsManager metrics) {
        manager = metrics;
    }

    public static void event(Player player, String kind, String detail) {
        if (manager == null || player == null) return;
        manager.record(player.getUniqueId(), kind, manager.zoneOf(player), detail);
    }

    public static void event(Player player, String kind, String zone, String detail) {
        if (manager == null || player == null) return;
        manager.record(player.getUniqueId(), kind, zone, detail);
    }

    public static void event(UUID uuid, String kind, String zone, String detail) {
        if (manager == null || uuid == null) return;
        manager.record(uuid, kind, zone, detail);
    }

    // Essence in (amount above 0) or out (below 0), by where: level_up, sell, perk...
    public static void essence(Player player, long amount, String source) {
        if (manager != null && player != null && amount != 0) manager.essence(player.getUniqueId(), amount, source);
    }

    public static void mineReset(MetricStore.MineReset reset) {
        if (manager != null) manager.mineReset(reset);
    }

    public static void gauntletRun(MetricStore.GauntletRunRow row) {
        if (manager != null) manager.gauntletRun(row);
    }

    public static void gauntletFloor(MetricStore.GauntletFloorRow row) {
        if (manager != null) manager.gauntletFloor(row);
    }

    // "a=1 b=two", values with spaces get them as underscores so the pairs stay apart
    public static String kv(Object... pairs) {
        StringJoiner out = new StringJoiner(" ");
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            Object value = pairs[i + 1];
            out.add(pairs[i] + "=" + (value == null ? "" : String.valueOf(value).replace(' ', '_')));
        }
        return out.toString();
    }
}
