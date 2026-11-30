package org.charky.aurora.common.util;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;

// Every stat an item has lives in its PDC, written when the item is drawn (ItemFactory).
// Lore is display text only, so an anvil rename can never fake or wipe a value
public final class ItemStats {
    private ItemStats() {
    }

    public static double value(ItemStack item, String stat) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return 0;

        PersistentDataContainer stats = item.getItemMeta().getPersistentDataContainer()
                .get(DataKeys.STAT_KEY, PersistentDataType.TAG_CONTAINER);
        if (stats == null) return 0;
        return stats.getOrDefault(key(stat), PersistentDataType.DOUBLE, 0.0);
    }

    // Rounded, for the formulas that still count whole levels
    public static int level(ItemStack item, String stat) {
        return (int) Math.round(value(item, stat));
    }

    // Average over the slots, an empty slot counts as 0, so a full set reads as its value
    public static double average(ItemStack[] items, String stat) {
        if (items.length == 0) return 0.0;

        double total = 0;
        for (ItemStack item : items) total += value(item, stat);
        return total / items.length;
    }

    // Writes the stats onto an item being drawn, replacing any it had
    public static void write(ItemMeta meta, Map<String, ? extends Number> stats) {
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        PersistentDataContainer container = pdc.getAdapterContext().newPersistentDataContainer();
        stats.forEach((stat, value) -> container.set(key(stat), PersistentDataType.DOUBLE, value.doubleValue()));
        pdc.set(DataKeys.STAT_KEY, PersistentDataType.TAG_CONTAINER, container);
    }

    private static NamespacedKey key(String stat) {
        return new NamespacedKey("aurora", stat.toLowerCase());
    }
}
