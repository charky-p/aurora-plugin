package org.charky.aurora.features.farming;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

// Wheat farming, a side game mode like fishing (DESIGN.md). SCAFFOLD ONLY: not
// registered in Aurora yet, and nothing here is saved or read from the CSVs.
//
// The loop: a farm is a set of plots (FarmPlot) of wheat. Breaking ripe wheat in a
// plot harvests it: the crop drops back to a seedling and grows again, and the wheat
// goes to the player. Unripe wheat can't be broken. The hoe is levelled like the
// fishing rod, per farm:
//  - Fortune: more wheat a crop, past the crop's density like a block
//  - Growth: shortens the regrowth
//  - Sweep: harvests the ripe wheat around the one broken
//
// Still to do before it's playable:
//  - farms.csv / hoe steps in scripts/data, generated to farming.yml, loaded in DataRegistry
//  - a FarmingStore (plots and hoe levels) like FishingStore, and /aurora farmplot to mark plots
//  - drops to the backpack and collections, a Farmer who sells hoe upgrades and buys wheat
//  - registering the listener in Aurora.onEnable, metrics, and ripening crops left mid-growth on restart
public class FarmingManager implements Listener {
    // Seconds from a harvest to ripe again, before Growth
    public static final int REGROW_SECONDS = 30;

    private final Plugin plugin;
    private final Map<String, FarmPlot> plots = new ConcurrentHashMap<>();
    // Hoe levels a player, by stat (fortune, growth, sweep). Placeholder until it's stored
    private final Map<UUID, Map<String, Integer>> hoes = new ConcurrentHashMap<>();
    private Harvested onHarvest = (player, plot, wheat) -> {};

    public interface Harvested {
        void accept(Player player, FarmPlot plot, int wheat);
    }

    public FarmingManager(Plugin plugin) {
        this.plugin = plugin;
    }

    public void setOnHarvest(Harvested onHarvest) {
        this.onHarvest = onHarvest;
    }

    public void addPlot(FarmPlot plot) {
        plots.put(plot.name(), plot);
    }

    public FarmPlot plotAt(Location at) {
        for (FarmPlot plot : plots.values()) if (plot.contains(at)) return plot;
        return null;
    }

    public int level(Player player, String stat) {
        return hoes.getOrDefault(player.getUniqueId(), Map.of()).getOrDefault(stat, 0);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.WHEAT) return;
        FarmPlot plot = plotAt(block.getLocation());
        if (plot == null) return;
        event.setCancelled(true);
        if (!(block.getBlockData() instanceof Ageable crop) || crop.getAge() < crop.getMaximumAge()) return;
        Player player = event.getPlayer();
        int wheat = harvest(block, player);
        // TODO Sweep: harvest the ripe wheat within level(player, "sweep") blocks too
        onHarvest.accept(player, plot, wheat);
        player.playSound(block.getLocation(), Sound.BLOCK_CROP_BREAK, 1f, 1f);
    }

    // Drops the crop back to a seedling, starts its regrowth and says how much wheat it gave
    private int harvest(Block block, Player player) {
        Ageable crop = (Ageable) block.getBlockData();
        crop.setAge(0);
        block.setBlockData(crop);
        regrow(block, player);
        // TODO the real curve: Fortune past the crop's density, like MineListener
        double fortune = level(player, "fortune") * 0.2;
        int wheat = 1 + (int) fortune;
        if (ThreadLocalRandom.current().nextDouble() < fortune % 1) wheat++;
        return wheat;
    }

    // Grows the crop one stage at a time, so it's ripe again after the regrowth time
    private void regrow(Block block, Player player) {
        int seconds = Math.max(5, REGROW_SECONDS - 2 * level(player, "growth"));
        Ageable crop = (Ageable) block.getBlockData();
        long perStage = Math.max(1, seconds * 20L / crop.getMaximumAge());
        for (int stage = 1; stage <= crop.getMaximumAge(); stage++) {
            int age = stage;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (block.getType() != Material.WHEAT || !(block.getBlockData() instanceof Ageable now)) return;
                if (now.getAge() >= age) return;
                now.setAge(age);
                block.setBlockData(now);
            }, perStage * stage);
        }
    }
}
