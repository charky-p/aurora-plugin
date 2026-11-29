package org.charky.aurora.features.player;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.core.DataRegistry;

// The Backpack item is gone: the backpack opens with /backpack (/bp) and from the Aurora
// menu. Whoever still carries the old item has it taken away when they join or respawn
public class BackpackItemListener implements Listener {
    // In gear_other.csv, kept so the old item is still known when it is found
    public static final String ITEM_ID = "starter_backpack";

    private final Aurora plugin;

    public BackpackItemListener(Aurora plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        removeFrom(event.getPlayer());
    }

    // Next tick, the inventory is not the respawned one yet during the event
    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) removeFrom(player);
        });
    }

    public static void removeFrom(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (isBackpack(inventory.getItem(slot))) inventory.setItem(slot, null);
        }
        if (isBackpack(player.getItemOnCursor())) player.setItemOnCursor(null);
    }

    private static boolean isBackpack(ItemStack item) {
        return ITEM_ID.equals(DataRegistry.itemId(item));
    }
}
