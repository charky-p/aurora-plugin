package org.charky.aurora.features.mine;

import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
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
// a mine (drops, XP, Coins, pets, mining mobs) and stays where it is. Efficiency
// (efficiency) makes it quicker
public class AutoMines implements Listener {
    private static final long EVERY_TICKS = 2L;
    private static final double REACH = 5.0;
    // How often the arm swings while mining, as a player holding the button would
    private static final int SWING_TICKS = 4;
    private static final double VIEW_DISTANCE = 32;

    // What a player is working on: the block and how many ticks into it
    private record Progress(Location block, int ticks) {
    }

    private final Plugin plugin;
    private final AutoMineStore store;
    private final DataRegistry registry;
    // "world:x:y:z" -> block id, by name so spots in worlds loaded later still count
    private final Map<String, String> spots = new HashMap<>();
    private final Map<UUID, Progress> working = new HashMap<>();
    private MineListener mining;

    public AutoMines(Plugin plugin, AutoMineStore store, DataRegistry registry) {
        this.plugin = plugin;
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
            if (blockId == null || !registry.hasBlock(blockId) || !mining.mines(tool, target.getType())
                    || org.charky.aurora.features.tool.ToolManager.someoneElses(player, tool)) {
                if (progress != null) stop(player, progress);
                continue;
            }
            Location at = target.getLocation();
            int ticks = (progress != null && progress.block().equals(at) ? progress.ticks() : 0) + (int) EVERY_TICKS;
            if (progress != null && !progress.block().equals(at)) stop(player, progress);
            // The same time as the block in a mine (MiningSpeed); too far short of its
            // density, it doesn't crack, and mining it once says what it needs
            double efficiency = ItemStats.value(tool, "efficiency");
            int density = registry.getDensity(blockId);
            if (!MiningSpeed.canMine(efficiency, density)) {
                if (progress != null) stop(player, progress);
                player.sendActionBar(org.charky.aurora.common.util.TextUtils.parse(
                        "<bad><b>Needs ⛏ Efficiency " + (density - MiningSpeed.MAX_SHORT)));
                continue;
            }
            int needed = MiningSpeed.ticks(efficiency, density,
                    ((org.charky.aurora.core.Aurora) plugin).getBoosters().haste(player.getUniqueId()));
            // Mined like any block: the arm swings and each swing knocks a crumb off
            if (ticks % SWING_TICKS == 0) {
                player.swingMainHand();
                player.getWorld().playSound(at, target.getBlockSoundGroup().getHitSound(), 0.4f, 0.8f);
            }
            if (ticks >= needed) {
                mining.automine(player, tool, target, blockId);
                // The real break, its sound and pieces, while the block stays
                target.getWorld().playEffect(at, Effect.STEP_SOUND, target.getType());
                ticks = 0;
            }
            crack(player, at, Math.min(0.99f, (float) ticks / needed));
            working.put(player.getUniqueId(), new Progress(at, ticks));
        }
    }

    private static String key(Block block) {
        return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    private void stop(Player player, Progress progress) {
        working.remove(player.getUniqueId());
        crack(player, progress.block(), 0f);
    }

    // The crack, seen by everyone near as this player's, like a real dig
    private static void crack(Player miner, Location at, float progress) {
        for (Player viewer : at.getWorld().getPlayers()) {
            if (viewer.getLocation().distanceSquared(at) <= VIEW_DISTANCE * VIEW_DISTANCE) viewer.sendBlockDamage(at, progress, miner);
        }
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
