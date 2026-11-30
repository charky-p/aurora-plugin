package org.charky.aurora.features.mine;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.util.ItemStats;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.database.AutoMineStore;
import org.charky.aurora.core.database.AutoMineStore.Spot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Automine blocks: blocks placed around a mine (/a mine automine add <block>) that mine
// themselves while a player looks at one, close enough to reach, with a tool that mines
// it. A crack grows over it and each time it is through, it pays like the same block in
// a mine (drops, XP, Coins, pets, mining mobs) and stays where it is. Mining Speed
// (efficiency) makes it quicker
public class AutoMines implements Listener {
    private static final long EVERY_TICKS = 2L;
    private static final double REACH = 5.0;
    // Ticks for one block, less a tick per level of Mining Speed, never under MIN_TICKS
    static final int BASE_TICKS = 30;
    static final int MIN_TICKS = 6;

    // What a player is working on: the block and how many ticks into it
    private record Progress(Location block, int ticks) {
    }

    private final AutoMineStore store;
    private final DataRegistry registry;
    // "world:x:y:z" -> block id, by name so spots in worlds loaded later still count
    private final Map<String, String> spots = new HashMap<>();
    private final Map<UUID, Progress> working = new HashMap<>();
    private MineListener mining;

    public AutoMines(Plugin plugin, AutoMineStore store, DataRegistry registry) {
        this.store = store;
        this.registry = registry;
        for (Spot spot : store.loadAll()) spots.put(spot.world() + ":" + spot.x() + ":" + spot.y() + ":" + spot.z(), spot.block());
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, EVERY_TICKS);
    }

    // The mining code, set once the listeners exist
    public void setMining(MineListener mining) {
        this.mining = mining;
    }

    // Turns the block into an automine block of a blocks.csv block, in that block's look
    public void add(Block block, String blockId) {
        block.setType(registry.getMaterial(blockId), false);
        spots.put(key(block), blockId);
        store.save(new Spot(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), blockId));
    }

    // False when the block was not one
    public boolean remove(Block block) {
        if (spots.remove(key(block)) == null) return false;
        store.remove(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        return true;
    }

    public String at(Block block) {
        return spots.get(key(block));
    }

    public int count() {
        return spots.size();
    }

    private void tick() {
        if (mining == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            Block target = player.getTargetBlockExact((int) REACH);
            String blockId = target == null ? null : spots.get(key(target));
            ItemStack tool = player.getInventory().getItemInMainHand();
            Progress progress = working.get(player.getUniqueId());
            if (blockId == null || !registry.hasBlock(blockId) || !mining.mines(tool, target.getType())) {
                if (progress != null) stop(player, progress);
                continue;
            }
            Location at = target.getLocation();
            int ticks = (progress != null && progress.block().equals(at) ? progress.ticks() : 0) + (int) EVERY_TICKS;
            if (progress != null && !progress.block().equals(at)) stop(player, progress);
            int needed = ticksFor(ItemStats.level(tool, "efficiency"));
            if (ticks >= needed) {
                mining.automine(player, tool, target, blockId);
                player.playSound(at, target.getBlockSoundGroup().getBreakSound(), 0.6f, 1f);
                target.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0.5, 0.5, 0.5), 12, 0.3, 0.3, 0.3, target.getBlockData());
                ticks = 0;
            }
            player.sendBlockDamage(at, Math.min(0.99f, (float) ticks / needed));
            working.put(player.getUniqueId(), new Progress(at, ticks));
        }
    }

    private static String key(Block block) {
        return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    static int ticksFor(int efficiency) {
        return Math.max(MIN_TICKS, BASE_TICKS - Math.max(0, efficiency));
    }

    private void stop(Player player, Progress progress) {
        working.remove(player.getUniqueId());
        player.sendBlockDamage(progress.block(), 0f);
    }

    // Nobody breaks one for real, not even an admin: remove it with the command first
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (spots.containsKey(key(event.getBlock()))) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        working.remove(event.getPlayer().getUniqueId());
    }

    // The blocks.csv blocks it can be, for tab completion
    public List<String> blocks(String typed) {
        return registry.getBlocks(typed.toLowerCase());
    }

    // The block a placed automine shows as, for messages
    public Material look(String blockId) {
        return registry.getMaterial(blockId);
    }
}
