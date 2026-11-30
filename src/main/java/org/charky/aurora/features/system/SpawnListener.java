package org.charky.aurora.features.system;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.charky.aurora.core.Aurora;

public class SpawnListener implements Listener {
    private final Aurora plugin;

    public SpawnListener(Aurora plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();

        // The world's own spawn, else the main one: never vanilla's default world
        Location spawnLocation = plugin.getSpawn(player.getWorld());
        if (spawnLocation == null) spawnLocation = plugin.getMainSpawn();
        if (spawnLocation != null) event.setRespawnLocation(spawnLocation);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Location spawn = plugin.getMainSpawn();
        if (spawn != null) event.getPlayer().teleport(spawn);
    }
}
