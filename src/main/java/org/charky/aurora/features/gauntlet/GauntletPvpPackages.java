package org.charky.aurora.features.gauntlet;

import org.bukkit.Bukkit;
import org.bukkit.Color;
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
import org.charky.aurora.features.gauntlet.GauntletExtras.PackageTier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// Care packages in the PvP zone: every pvp_package_minutes, whether anyone is there or
// not, a chest lands at one of its spots (/aurora gauntlet pvppackage). Its tier is rolled by
// weight (pvp_package_tiers.csv), from a supply drop to the rare Sky Package (the zone's
// only elytra) and the legendary one with a mace, then filled with that tier's loot
// (pvp_package.csv): gear, food and supplies. Gear is gear:<id>@<level> or
// @<low>-<high> for a level picked between them, pvp_package_gear_level without one. While it lies, a beam and a turning ring of its tier's colour mark
// it. They stack up, one to a spot, until every spot has one; each goes once emptied,
// or after pvp_package_seconds.
// What is in it is PvP loot like the rest, gone when whoever took it dies or leaves the zone
final class GauntletPvpPackages implements Listener {
    private final GauntletManager manager;
    private final GauntletPvp pvp;
    // A package lying at its spot: its tier and when it landed
    private record Lying(PackageTier tier, long landed) {
    }

    private final Map<Location, Lying> chests = new HashMap<>();
    private long next;

    GauntletPvpPackages(Plugin plugin, GauntletManager manager, GauntletPvp pvp) {
        this.manager = manager;
        this.pvp = pvp;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 100L, 20L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::sparkle, 100L, 4L);
    }

    // Each chest's tier colour: a beam up from it to be seen from afar, and a ring turning around it
    private void sparkle() {
        chests.forEach((chest, lying) -> {
            if (chest.isChunkLoaded()) sparkle(chest, lying.tier());
        });
    }

    private static void sparkle(Location chest, PackageTier tier) {
        Particle.DustOptions dust = new Particle.DustOptions(colour(tier), 1.4f);
        Location centre = chest.clone().add(0.5, 0.5, 0.5);
        for (double y = 1; y <= 8; y += 0.5) chest.getWorld().spawnParticle(Particle.DUST, centre.clone().add(0, y, 0), 1, 0, 0, 0, 0, dust);
        double turn = (System.currentTimeMillis() % 2000) / 2000.0 * Math.PI * 2;
        for (int i = 0; i < 6; i++) {
            double angle = turn + i * Math.PI / 3;
            chest.getWorld().spawnParticle(Particle.DUST, centre.clone().add(Math.cos(angle) * 0.9, 0.2, Math.sin(angle) * 0.9), 1, 0, 0, 0, 0, dust);
        }
    }

    private static Color colour(PackageTier tier) {
        try {
            return Color.fromRGB(Integer.parseInt(tier.colour().substring(1), 16));
        } catch (RuntimeException e) {
            return Color.WHITE;
        }
    }

    private GauntletData data() {
        return manager.data();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        double lasts = data().setting("pvp_package_seconds", 600) * 1000;
        for (Map.Entry<Location, Lying> entry : List.copyOf(chests.entrySet())) {
            if (now - entry.getValue().landed() > lasts) remove(entry.getKey());
        }
        List<Location> spots = manager.arena().pvpPackages();
        if (spots.isEmpty() || spots.getFirst().getWorld() == null) return;
        long every = (long) (data().setting("pvp_package_minutes", 1) * 60_000);
        if (next == 0) next = now + every;
        if (now < next) return;
        next = now + every;
        // A spot with nothing on it, every spot full and none lands
        List<Location> free = new ArrayList<>();
        for (Location spot : spots) {
            if (!chests.containsKey(spot.getBlock().getLocation()) && spot.getBlock().getType() == Material.AIR) free.add(spot);
        }
        PackageTier tier = rollTier();
        if (tier != null && !free.isEmpty()) land(free.get(ThreadLocalRandom.current().nextInt(free.size())), tier);
    }

    // A tier by its weight, null with none in the data
    private PackageTier rollTier() {
        List<PackageTier> tiers = data().extras().pvpPackageTiers();
        double roll = ThreadLocalRandom.current().nextDouble(tiers.stream().mapToDouble(PackageTier::weight).sum());
        for (PackageTier tier : tiers) {
            roll -= tier.weight();
            if (roll < 0) return tier;
        }
        return null;
    }

    // Care loot as it is named, or gear:<id>[@level or @low-high] made as gauntlet gear
    private ItemStack item(String id, int amount) {
        if (!id.startsWith("gear:")) {
            ItemStack item = GauntletCarePackage.lootItem(id, amount);
            if (item != null && item.getType() == Material.ELYTRA) item.editMeta(meta -> meta.setUnbreakable(true));
            return item;
        }
        String[] parts = id.substring("gear:".length()).split("@", 2);
        GauntletData.Gear gear = data().gear().get(parts[0]);
        if (gear == null) return null;
        GauntletData.GearLevel level = null;
        for (int l = gearLevel(parts.length == 2 ? parts[1] : ""); l >= 0 && level == null; l--) level = data().level(l);
        return level == null ? null : GauntletGear.build(manager.registry(), gear, level);
    }

    // "15" or "10-20" (a level between them), pvp_package_gear_level for anything else
    private int gearLevel(String range) {
        String[] ends = range.split("-", 2);
        try {
            int low = Integer.parseInt(ends[0].trim());
            int high = ends.length == 2 ? Integer.parseInt(ends[1].trim()) : low;
            return ThreadLocalRandom.current().nextInt(Math.min(low, high), Math.max(low, high) + 1);
        } catch (NumberFormatException e) {
            return (int) data().setting("pvp_package_gear_level", 25);
        }
    }

    private void land(Location at, PackageTier tier) {
        Block block = at.getBlock();
        block.setType(Material.CHEST);
        if (!(block.getState() instanceof Chest box)) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (PackageLoot loot : data().extras().pvpPackage()) {
            if (!loot.tier().equals(tier.id()) || random.nextDouble(100) >= loot.chance()) continue;
            ItemStack item = item(loot.item(), random.nextInt(loot.min(), Math.max(loot.min(), loot.max()) + 1));
            if (item == null) continue;
            GauntletGear.markRunItem(item);
            box.getBlockInventory().addItem(item);
        }
        Location chest = block.getLocation();
        chests.put(chest, new Lying(tier, System.currentTimeMillis()));
        // The last two tiers, the Sky and legendary packages, land louder
        List<PackageTier> tiers = data().extras().pvpPackageTiers();
        boolean big = tiers.indexOf(tier) >= tiers.size() - 2;
        block.getWorld().spawnParticle(big ? Particle.TOTEM_OF_UNDYING : Particle.FIREWORK, chest.clone().add(0.5, 1, 0.5),
                big ? 120 : 40, 0.4, 0.6, 0.4, big ? 0.3 : 0.05);
        block.getWorld().playSound(chest, big ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1f);
        // Only Rare and up are told in chat, a supply drop just lands
        if (tiers.indexOf(tier) == 0) return;
        for (Player player : block.getWorld().getPlayers()) {
            if (pvp.inZone(player)) TextUtils.send(player, tier.name() + " <reset><gray>landed in the PvP zone" + (big ? ", <yellow>go get it!" : ""));
        }
    }

    // The server stops: every package still lying there goes, so none is left in the world
    void shutdown() {
        List.copyOf(chests.keySet()).forEach(this::remove);
    }

    private void remove(Location chest) {
        if (chests.remove(chest) == null) return;
        Block block = chest.getBlock();
        if (block.getState() instanceof Chest box) box.getBlockInventory().clear();
        if (block.getType() == Material.CHEST) block.setType(Material.AIR);
        block.getWorld().spawnParticle(Particle.POOF, chest.clone().add(0.5, 0.5, 0.5), 15, 0.3, 0.3, 0.3, 0.02);
    }

    // Closed empty: it goes
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Chest box) || !event.getInventory().isEmpty()) return;
        remove(box.getBlock().getLocation());
    }
}
