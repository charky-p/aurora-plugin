package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import org.charky.aurora.common.util.TextUtils;

import java.util.List;
import java.util.UUID;

// The PvP zone's one elytra: it lies glowing at its spawn (/aurora gauntlet elytraspawn)
// until someone in the zone picks it up, with pvp_elytra_rockets rockets. Whoever has it
// drops it where they die, glowing, and anyone can take it from them; dropped, it lies
// pvp_elytra_despawn seconds before it goes back to its spawn. Leaving the zone with it
// sends it back too (the setup comes back without it). There is only ever one, it is
// never copied into PvP loot, clear-lag leaves it alone and it is not saved with the world
final class GauntletPvpElytra implements Listener {
    static final String PLACE = "elytra";
    private static final NamespacedKey KEY = new NamespacedKey("aurora", "gauntlet_pvp_elytra");

    private final Plugin plugin;
    private final GauntletManager manager;
    private final GauntletPvp pvp;
    // Who has it, or the item it lies as, and when it was dropped (0 at its spawn)
    private UUID holder;
    private UUID item;
    private long droppedAt;
    // Where the tracked one last lay, to tell an unloaded chunk from it being gone
    private Location itemAt;
    // When the holder was first seen without it: a moment on the cursor or in a menu is
    // not losing it, MISSING_MS of it is
    private long missingSince;
    private static final long MISSING_MS = 5000;

    GauntletPvpElytra(Plugin plugin, GauntletManager manager, GauntletPvp pvp) {
        this.plugin = plugin;
        this.manager = manager;
        this.pvp = pvp;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 20L);
    }

    static boolean isElytra(ItemStack stack) {
        return stack != null && stack.hasItemMeta() && stack.getItemMeta().getPersistentDataContainer().has(KEY, PersistentDataType.BYTE);
    }

    private static ItemStack make() {
        ItemStack elytra = new ItemStack(Material.ELYTRA);
        elytra.editMeta(meta -> {
            meta.displayName(TextUtils.parse("<!italic><light_purple><b>Arena Elytra"));
            meta.lore(List.of(TextUtils.parse("<!italic><gray>The PvP zone's only one: wear it"),
                    TextUtils.parse("<!italic><gray>and fly. You drop it when you die.")));
            meta.setUnbreakable(true);
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.BYTE, (byte) 1);
        });
        return elytra;
    }

    // Every second: who had it still has it in the zone, a dropped one lies its time,
    // and with nobody having it and nothing lying about it comes back at its spawn
    private void tick() {
        Location spawn = manager.arena().place(PLACE);
        if (spawn == null || spawn.getWorld() == null) return;
        if (holder != null) {
            Player player = Bukkit.getPlayer(holder);
            boolean lost = player == null || !pvp.inZone(player);
            if (!lost && !carries(player)) {
                if (missingSince == 0) missingSince = System.currentTimeMillis();
                lost = System.currentTimeMillis() - missingSince > MISSING_MS;
            } else if (!lost) {
                missingSince = 0;
            }
            if (lost) {
                // Whatever copy they may still have goes, there is only ever one
                if (player != null) removeFrom(player);
                holder = null;
                missingSince = 0;
            }
        }
        // Nobody in the zone: it is left as it is. Its chunk may be unloaded, and then the
        // elytra lying there can't be seen, which is not the same as it being gone
        boolean anyone = spawn.getWorld().getPlayers().stream().anyMatch(pvp::inZone);
        if (!anyone) return;
        if (item != null) {
            Entity entity = Bukkit.getEntity(item);
            long lies = (long) (manager.data().setting("pvp_elytra_despawn", 300) * 1000);
            if (entity == null || !entity.isValid()) {
                if (itemAt == null || itemAt.isChunkLoaded()) item = null;
            } else if (droppedAt > 0 && System.currentTimeMillis() - droppedAt > lies) {
                entity.remove();
                item = null;
                tellZone("<light_purple>The Arena Elytra <gray>has gone back to its spawn");
            } else {
                itemAt = entity.getLocation();
            }
        }
        sweep();
        if (holder == null && item == null && spawn.isChunkLoaded()) lay(spawn, false);
    }

    // Only ever one: any other Arena Elytra lying in the world goes. With none tracked,
    // one already lying about is taken as it instead of dropping a new one
    private void sweep() {
        World world = manager.arena().place(PLACE).getWorld();
        for (Item lying : world.getEntitiesByClass(Item.class)) {
            if (!isElytra(lying.getItemStack())) continue;
            if (holder == null && item == null) {
                prepare(lying, false);
                itemAt = lying.getLocation();
            } else if (!lying.getUniqueId().equals(item)) {
                lying.remove();
            }
        }
    }

    // The elytra lying at a spot, glowing; dropped ones count down to going back
    private void lay(Location at, boolean dropped) {
        Item drop = at.getWorld().dropItem(at, make());
        if (!dropped) drop.setVelocity(new Vector());
        prepare(drop, dropped);
        if (!dropped) {
            at.getWorld().spawnParticle(Particle.END_ROD, at.clone().add(0, 0.5, 0), 20, 0.3, 0.4, 0.3, 0.05);
            tellZone("<light_purple><b>ARENA ELYTRA</b> <gray>is waiting at its spawn, grab it!");
        }
    }

    private void prepare(Item drop, boolean dropped) {
        drop.setGlowing(true);
        drop.setUnlimitedLifetime(true);
        drop.setPersistent(false);
        drop.setCanMobPickup(false);
        item = drop.getUniqueId();
        itemAt = drop.getLocation();
        holder = null;
        droppedAt = dropped ? System.currentTimeMillis() : 0;
    }

    // In the inventory, worn, on the cursor (of the player's own inventory or any menu
    // open) or put in whatever they have open
    private static boolean carries(Player player) {
        for (ItemStack stack : player.getInventory().getContents()) if (isElytra(stack)) return true;
        if (isElytra(player.getItemOnCursor()) || isElytra(player.getOpenInventory().getCursor())) return true;
        for (ItemStack stack : player.getOpenInventory().getTopInventory().getContents()) if (isElytra(stack)) return true;
        return false;
    }

    private static void removeFrom(Player player) {
        org.bukkit.inventory.PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) if (isElytra(inventory.getItem(slot))) inventory.setItem(slot, null);
        if (isElytra(player.getItemOnCursor())) player.setItemOnCursor(null);
    }

    private void tellZone(String message) {
        Location spawn = manager.arena().place(PLACE);
        if (spawn == null || spawn.getWorld() == null) return;
        for (Player player : spawn.getWorld().getPlayers()) if (pvp.inZone(player)) TextUtils.send(player, message);
    }

    // Only someone in the zone takes it, with its rockets
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!isElytra(event.getItem().getItemStack())) return;
        if (!(event.getEntity() instanceof Player player) || !pvp.inZone(player)) {
            event.setCancelled(true);
            return;
        }
        holder = player.getUniqueId();
        item = null;
        missingSince = 0;
        Metrics.event(player, "gauntlet_elytra", "gauntlet", "");
        int rockets = (int) manager.data().setting("pvp_elytra_rockets", 8);
        if (rockets > 0) {
            ItemStack fireworks = new ItemStack(Material.FIREWORK_ROCKET, rockets);
            GauntletGear.markRunItem(fireworks);
            player.getInventory().addItem(fireworks);
        }
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_ELYTRA, 1f, 1.2f);
        tellZone("<light_purple>" + player.getName() + " <gray>has the <light_purple>Arena Elytra");
    }

    // Thrown away: it lies glowing, counting down to going back
    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (!isElytra(event.getItemDrop().getItemStack())) return;
        prepare(event.getItemDrop(), true);
    }

    // Whoever has it drops it where they die
    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getPlayer();
        if (holder == null || !holder.equals(victim.getUniqueId())) return;
        Location at = victim.getLocation();
        lay(at, true);
        tellZone("<light_purple>" + victim.getName() + " <gray>dropped the <light_purple>Arena Elytra<gray>, it glows where they fell");
    }
}
