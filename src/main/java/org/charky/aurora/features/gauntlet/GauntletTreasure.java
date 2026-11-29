package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

// Treasure vaults: after a floor with nothing else after it (no boss, boon, altar or
// merchant), from treasure_from, treasure_chance percent of the time the run gets a
// vault instead of going straight on: treasure_chests chests around the care package's
// spot for treasure_seconds. The first to open each one banks treasure_chest_kills of the
// floor's kills in Shards into the pot, and finds a little run loot inside. The next
// floor starts when the time is up, or soon after every chest is opened
final class GauntletTreasure implements Listener {
    private static final int[][] OFFSETS = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, -2}, {2, -2}, {-2, 2}};
    private static final List<String> LOOT = List.of("GOLDEN_APPLE", "ARROW", "SPLASH_POTION@HEALING", "COOKED_BEEF", "WIND_CHARGE");

    private final GauntletManager manager;
    private final GauntletRuns runs;

    GauntletTreasure(GauntletManager manager, GauntletRuns runs) {
        this.manager = manager;
        this.runs = runs;
    }

    private GauntletData data() {
        return manager.data();
    }

    boolean rolls(GauntletRun run) {
        return run.floor >= data().setting("treasure_from", 5)
                && ThreadLocalRandom.current().nextDouble(100) < data().setting("treasure_chance", 6);
    }

    void open(GauntletRun run) {
        GauntletArena arena = manager.arena();
        Location centre = arena.place(GauntletArena.PACKAGE);
        List<Player> online = run.online();
        if (online.isEmpty()) return;
        centre = centre == null ? online.getFirst().getLocation() : arena.inSlot(run.slot, centre);
        int chests = Math.clamp((int) data().setting("treasure_chests", 4), 1, OFFSETS.length);
        run.treasure.clear();
        for (int i = 0; i < chests; i++) {
            Block block = centre.clone().add(OFFSETS[i][0], 0, OFFSETS[i][1]).getBlock();
            if (block.getType() != Material.AIR) continue;
            block.setType(Material.CHEST);
            run.treasure.add(block.getLocation());
            run.treasurePlaced.add(block.getLocation());
            run.packages.add(block.getLocation());
            block.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, block.getLocation().add(0.5, 1, 0.5), 20, 0.3, 0.4, 0.3, 0.1);
        }
        if (run.treasure.isEmpty()) {
            runs.treasureOver(run);
            return;
        }
        int seconds = (int) data().setting("treasure_seconds", 30);
        for (Player player : online) {
            Metrics.event(player, "gauntlet_treasure", "gauntlet", Metrics.kv("run", run.id, "floor", run.floor, "chests", run.treasure.size()));
        }
        run.state = GauntletRun.State.TREASURE;
        run.treasureUntil = System.currentTimeMillis() + seconds * 1000L;
        run.sound(Sound.BLOCK_VAULT_OPEN_SHUTTER, 1f, 1f);
        run.sound(Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.8f);
        run.tell("<gold><b>TREASURE VAULT</b> <gray>" + run.treasure.size() + " chests for <white>" + seconds
                + " seconds</white>: open them for Shards!");
    }

    // Time up, or every chest opened: the chests go and the run goes on
    void tick(GauntletRun run) {
        long now = System.currentTimeMillis();
        if (run.treasure.isEmpty() && run.treasureUntil > now + 3000) run.treasureUntil = now + 3000;
        if (now < run.treasureUntil) return;
        close(run);
        runs.treasureOver(run);
    }

    void close(GauntletRun run) {
        for (Location at : new ArrayList<>(run.treasurePlaced)) {
            Block block = at.getBlock();
            if (block.getType() == Material.CHEST && block.getState() instanceof Chest chest) {
                chest.getBlockInventory().clear();
                block.setType(Material.AIR);
            }
            run.packages.remove(at);
        }
        run.treasurePlaced.clear();
        run.treasure.clear();
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player) || !(event.getInventory().getHolder(false) instanceof Chest chest)) return;
        GauntletRun run = runs.runOf(player);
        Location at = chest.getBlock().getLocation();
        if (run == null || run.state != GauntletRun.State.TREASURE || !run.treasure.remove(at)) return;
        GauntletData.Floor floor = data().floor(run.statFloor());
        int paid = floor == null ? 0 : (int) Math.round(floor.kill() * data().setting("treasure_chest_kills", 15));
        run.shards += paid;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 2; i++) {
            String id = LOOT.get(random.nextInt(LOOT.size()));
            ItemStack item = GauntletCarePackage.lootItem(id, id.equals("ARROW") ? 8 : id.equals("COOKED_BEEF") ? 4 : 1);
            if (item == null) continue;
            GauntletGear.markRunItem(item);
            chest.getBlockInventory().addItem(item);
        }
        player.playSound(at, Sound.BLOCK_CHEST_OPEN, 1f, 1.2f);
        at.getWorld().spawnParticle(Particle.WAX_OFF, at.clone().add(0.5, 1, 0.5), 20, 0.3, 0.3, 0.3, 0.5);
        Metrics.event(player, "gauntlet_treasure_chest", "gauntlet", Metrics.kv("run", run.id, "floor", run.floor, "shards", paid));
        run.tell("<gold>" + player.getName() + " <gray>opened a chest <aqua>+" + paid + " Shards"
                + (run.treasure.isEmpty() ? " <gray>- the vault is empty" : ""));
    }
}
