package org.charky.aurora.features.boss;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.combat.MobDamage;
import org.charky.aurora.features.spawner.MobData;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// The Pillager Camp's boss, the Raid Ravager with the Pillager Captain on its back
// (from the old mobpillager.sk). While the captain rides he fires a volley: an arrow at
// every player within VOLLEY_RANGE each VOLLEY_SECONDS, each a share of his crossbow
// shot. The ravager roars every ROAR_SECONDS, throwing back the players around it and
// slowing them. Kill the captain first and the ravager goes berserk: faster, and its
// hits land harder. Spawner mobs, not a key boss, so they get no boss bar
public class RaidRavager implements Listener {
    public static final String RAVAGER_ID = "quarry_ravager";
    public static final String CAPTAIN_ID = "pillager_captain";

    static final double VOLLEY_RANGE = 10;
    static final int VOLLEY_SECONDS = 1;
    // A volley arrow does this much of a crossbow shot of his
    static final double VOLLEY_DAMAGE = 0.4;
    static final double ROAR_RANGE = 5;
    static final int ROAR_SECONDS = 10;
    static final int DAZED_TICKS = 40;
    static final double BERSERK_SPEED = 1.3;
    static final double BERSERK_DAMAGE = 1.5;

    private final Aurora plugin;
    private final DataRegistry registry;
    private final NamespacedKey volleyKey;
    private final NamespacedKey berserkKey;
    private final Set<UUID> ravagers = new HashSet<>();
    private final Set<UUID> captains = new HashSet<>();
    private final BukkitTask task;
    private int seconds;

    public RaidRavager(Aurora plugin) {
        this.plugin = plugin;
        this.registry = plugin.getRegistry();
        this.volleyKey = new NamespacedKey(plugin, "captain_volley");
        this.berserkKey = new NamespacedKey(plugin, "berserk");
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    // The mob is tagged by the time it is added to the world
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        MobData mob = registry.mobOf(event.getEntity());
        if (mob == null) return;
        if (RAVAGER_ID.equalsIgnoreCase(mob.id())) ravagers.add(event.getEntity().getUniqueId());
        if (CAPTAIN_ID.equalsIgnoreCase(mob.id())) captains.add(event.getEntity().getUniqueId());
    }

    private void tick() {
        seconds++;
        if (seconds % VOLLEY_SECONDS == 0) {
            captains.removeIf(id -> {
                if (!(Bukkit.getEntity(id) instanceof LivingEntity captain) || captain.isDead()) return true;
                // Only while he rides; on foot he fights like any pillager
                if (captain.getVehicle() != null) volley(captain);
                return false;
            });
        }
        if (seconds % ROAR_SECONDS == 0) {
            ravagers.removeIf(id -> {
                if (!(Bukkit.getEntity(id) instanceof LivingEntity ravager) || ravager.isDead()) return true;
                roar(ravager);
                return false;
            });
        }
    }

    private void volley(LivingEntity captain) {
        Location from = captain.getEyeLocation().add(0, 0.5, 0);
        for (Player player : captain.getLocation().getNearbyPlayers(VOLLEY_RANGE)) {
            if (!player.getGameMode().isInvulnerable()) {
                Vector aim = player.getEyeLocation().toVector().subtract(from.toVector());
                if (aim.lengthSquared() < 0.01) continue;
                Arrow arrow = captain.getWorld().spawnArrow(from, aim.normalize(), 3f, 2f);
                arrow.setShooter(captain);
                arrow.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
                arrow.setDamage(0);
                arrow.getPersistentDataContainer().set(volleyKey, PersistentDataType.BYTE, (byte) 1);
                Bukkit.getScheduler().runTaskLater(plugin, arrow::remove, 60L);
            }
        }
        captain.getWorld().playSound(captain.getLocation(), Sound.ITEM_CROSSBOW_SHOOT, 1f, 1.2f);
    }

    private void roar(LivingEntity ravager) {
        boolean any = false;
        for (Player player : ravager.getLocation().getNearbyPlayers(ROAR_RANGE)) {
            if (player.getGameMode().isInvulnerable()) continue;
            Vector away = player.getLocation().toVector().subtract(ravager.getLocation().toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            player.setVelocity(away.normalize().multiply(2).setY(0.5));
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, DAZED_TICKS, 4));
            player.sendActionBar(TextUtils.parse("<gray>You have been dazed"));
            any = true;
        }
        if (any) {
            ravager.getWorld().playSound(ravager.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.5f, 1f);
            ravager.getWorld().spawnParticle(Particle.CLOUD, ravager.getLocation().add(0, 1, 0), 30, 2, 0.5, 2, 0.05);
        }
    }

    // The captain is down while his ravager still stands: it goes berserk
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        MobData mob = registry.mobOf(event.getEntity());
        if (mob == null || !CAPTAIN_ID.equalsIgnoreCase(mob.id())) return;
        captains.remove(event.getEntity().getUniqueId());
        Entity vehicle = event.getEntity().getVehicle();
        if (!(vehicle instanceof LivingEntity ravager) || ravager.isDead()) return;
        MobData mount = registry.mobOf(ravager);
        if (mount == null || !RAVAGER_ID.equalsIgnoreCase(mount.id())) return;
        ravager.getPersistentDataContainer().set(berserkKey, PersistentDataType.BYTE, (byte) 1);
        AttributeInstance speed = ravager.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(speed.getBaseValue() * BERSERK_SPEED);
        ravager.getWorld().playSound(ravager.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 2f, 0.6f);
        ravager.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, ravager.getLocation().add(0, 2, 0), 12, 1, 0.5, 1);
        for (Player player : ravager.getLocation().getNearbyPlayers(48)) {
            player.sendMessage(TextUtils.parse("<red><b>The Raid Ravager has gone berserk!"));
        }
    }

    // A volley arrow: nothing vanilla, a share of the captain's own shot instead
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVolleyHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)
                || !arrow.getPersistentDataContainer().has(volleyKey, PersistentDataType.BYTE)) return;
        event.setCancelled(true);
        arrow.remove();
        if (!(event.getEntity() instanceof Player player)) return;
        if (!(arrow.getShooter() instanceof LivingEntity captain)) return;
        MobData mob = registry.mobOf(captain);
        if (mob == null) return;
        player.damage(MobDamage.dealt(mob, player, true) * VOLLEY_DAMAGE);
    }

    // After CombatListener has set the hit: a berserk ravager's land harder
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBerserkHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        if (!event.getDamager().getPersistentDataContainer().has(berserkKey, PersistentDataType.BYTE)) return;
        event.setDamage(event.getDamage() * BERSERK_DAMAGE);
    }

    public void shutdown() {
        task.cancel();
    }
}
