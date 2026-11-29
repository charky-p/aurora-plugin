package org.charky.aurora.features.gauntlet;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

// Building in the PvP zone: anyone fighting there places blocks inside it, and water,
// and breaks only blocks placed by players, never the arena. A placed block goes by
// itself after pvp_block_seconds, and every one goes when the server stops. Lava, fire,
// TNT and the like are never placed (MineListener stops them everywhere else), water
// never flows out of the zone, and nothing is placed anywhere else in the Gauntlet
final class GauntletPvpBuild implements Listener {
    private static final Set<Material> NEVER = Set.of(Material.TNT, Material.FIRE, Material.SOUL_FIRE, Material.LAVA,
            Material.RESPAWN_ANCHOR, Material.END_CRYSTAL, Material.TNT_MINECART, Material.MAGMA_BLOCK, Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE, Material.WITHER_SKELETON_SKULL, Material.SPAWNER, Material.COMMAND_BLOCK);

    private final GauntletManager manager;
    private final GauntletPvp pvp;
    // Every block players placed in the zone, and when
    private final Map<Location, Long> placed = new HashMap<>();

    GauntletPvpBuild(Plugin plugin, GauntletManager manager, GauntletPvp pvp) {
        this.manager = manager;
        this.pvp = pvp;
        Bukkit.getScheduler().runTaskTimer(plugin, this::decay, 40L, 20L);
    }

    private boolean buildable(Player player, Location at) {
        return pvp.inZone(player) && manager.arena().inPvp(at);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (!manager.isHere(player) || manager.inRun(player) || manager.inDuel(player)) return;
        Block block = event.getBlockPlaced();
        if (buildable(player, block.getLocation()) && !NEVER.contains(block.getType())) {
            event.setCancelled(false);
            event.setBuild(true);
            placed.put(block.getLocation(), System.currentTimeMillis());
        } else if (!player.hasPermission("aurora.admin") || pvp.inZone(player)) {
            event.setCancelled(true);
        }
    }

    // Only what players placed breaks, and it drops nothing
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (!manager.isHere(player) || manager.inRun(player) || manager.inDuel(player)) return;
        Location at = event.getBlock().getLocation();
        if (placed.remove(at) != null) {
            event.setCancelled(false);
            event.setDropItems(false);
        } else if (pvp.inZone(player)) {
            event.setCancelled(true);
        }
    }

    // Water inside the zone, by someone fighting there; nothing else from a bucket
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBucket(PlayerBucketEmptyEvent event) {
        Player player = event.getPlayer();
        if (!manager.isHere(player)) return;
        Block block = event.getBlockClicked().getRelative(event.getBlockFace());
        boolean water = event.getBucket() == Material.WATER_BUCKET;
        if (water && buildable(player, block.getLocation()) && !manager.inRun(player) && !manager.inDuel(player)) {
            event.setCancelled(false);
            placed.put(block.getLocation(), System.currentTimeMillis());
        } else {
            event.setCancelled(true);
        }
    }

    // Water and lava never run out of the zone
    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (!manager.arena().isGauntletWorld(event.getBlock().getWorld())) return;
        if (manager.arena().inPvp(event.getBlock().getLocation()) && !manager.arena().inPvp(event.getToBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    // Every second: blocks placed longer than pvp_block_seconds ago go
    private void decay() {
        long lasts = (long) (manager.data().setting("pvp_block_seconds", 90) * 1000);
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<Location, Long>> it = placed.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Location, Long> entry = it.next();
            if (now - entry.getValue() < lasts) continue;
            clear(entry.getKey());
            it.remove();
        }
    }

    private static void clear(Location at) {
        if (at.getWorld() == null) return;
        at.getBlock().setType(Material.AIR, false);
    }

    // The server stops: nothing players built is left behind
    void shutdown() {
        for (Location at : placed.keySet()) clear(at);
        placed.clear();
    }
}
