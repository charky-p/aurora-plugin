package org.charky.aurora.features.gauntlet;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.PackageLoot;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

// Care packages in the PvP zone (pvp_package.csv): every pvp_package_minutes, while
// someone is in the zone, a chest lands at one of its spots (/aurora gauntlet pvppackage)
// with movement and ammunition only: wind charges, rockets, arrows. One at a time; it
// goes once emptied, or after pvp_package_seconds. What is in it is PvP loot like the
// rest, gone when whoever took it dies or leaves the zone
final class GauntletPvpPackages implements Listener {
    private final GauntletManager manager;
    private final GauntletPvp pvp;
    private Location chest;
    private long landed;
    private long next;

    GauntletPvpPackages(Plugin plugin, GauntletManager manager, GauntletPvp pvp) {
        this.manager = manager;
        this.pvp = pvp;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 100L, 20L);
    }

    private GauntletData data() {
        return manager.data();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (chest != null && now - landed > data().setting("pvp_package_seconds", 120) * 1000) remove();
        if (chest != null) return;
        List<Location> spots = manager.arena().pvpPackages();
        if (spots.isEmpty() || spots.getFirst().getWorld() == null) return;
        boolean anyone = spots.getFirst().getWorld().getPlayers().stream().anyMatch(pvp::inZone);
        if (!anyone) {
            next = 0;
            return;
        }
        long every = (long) (data().setting("pvp_package_minutes", 3) * 60_000);
        if (next == 0) next = now + every;
        if (now < next) return;
        next = now + every;
        land(spots.get(ThreadLocalRandom.current().nextInt(spots.size())));
    }

    private void land(Location at) {
        Block block = at.getBlock();
        if (block.getType() != Material.AIR) return;
        block.setType(Material.CHEST);
        if (!(block.getState() instanceof Chest box)) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (PackageLoot loot : data().extras().pvpPackage()) {
            if (random.nextDouble(100) >= loot.chance()) continue;
            ItemStack item = GauntletCarePackage.lootItem(loot.item(), random.nextInt(loot.min(), Math.max(loot.min(), loot.max()) + 1));
            if (item == null) continue;
            // Marked like the elytra's rockets, so they stack with them
            GauntletGear.markRunItem(item);
            box.getBlockInventory().addItem(item);
        }
        chest = block.getLocation();
        landed = System.currentTimeMillis();
        block.getWorld().spawnParticle(Particle.FIREWORK, chest.clone().add(0.5, 1, 0.5), 40, 0.4, 0.6, 0.4, 0.05);
        block.getWorld().playSound(chest, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1f);
        for (Player player : block.getWorld().getPlayers()) {
            if (pvp.inZone(player)) TextUtils.send(player, "<gold><b>CARE PACKAGE</b> <gray>landed in the PvP zone: wind charges, rockets, arrows");
        }
    }

    // The server stops: a package still lying there goes, so none is left in the world
    void shutdown() {
        remove();
    }

    private void remove() {
        if (chest == null) return;
        Block block = chest.getBlock();
        if (block.getState() instanceof Chest box) box.getBlockInventory().clear();
        if (block.getType() == Material.CHEST) block.setType(Material.AIR);
        block.getWorld().spawnParticle(Particle.POOF, chest.clone().add(0.5, 0.5, 0.5), 15, 0.3, 0.3, 0.3, 0.02);
        chest = null;
    }

    // Closed empty: it goes
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (chest == null || !(event.getInventory().getHolder(false) instanceof Chest box)) return;
        if (box.getBlock().getLocation().equals(chest) && event.getInventory().isEmpty()) remove();
    }
}
