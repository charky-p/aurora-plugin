package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.charky.aurora.common.util.ItemStats;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.combat.CombatFormulas;
import org.charky.aurora.features.combat.CustomHealth;
import org.charky.aurora.features.gauntlet.GauntletExtras.Ability;
import org.charky.aurora.features.gauntlet.GauntletRun.Member;
import org.charky.aurora.features.spawner.MobData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// Weapon abilities (abilities.csv), in runs only: sneak + right click with a forge
// weapon (or a shield in either hand) uses its ability, then it waits its cooldown.
// Damage is a share of the weapon's own hit (10 + its Sharpness or Power bonus) times
// the run's damage bonuses, less each mob's defence. A rank past the first adds
// ability_rank_damage percent and takes ability_rank_cooldown percent off the cooldown;
// Quick Recovery takes more off (at most half). Never in PvP, duels or the lobby
final class GauntletAbilities implements Listener {
    private static final String BLAST_BOLT = "aurora_blast_bolt";
    // Quick Recovery takes at most this much off
    private static final double MAX_RECOVERY = 50;
    private static final int BULWARK_TICKS = 80;

    private final Plugin plugin;
    private final GauntletManager manager;
    private final GauntletRuns runs;
    private final GauntletBonuses bonuses;
    // When each player's ability on each gear is ready again, in ms
    private final Map<UUID, Map<String, Long>> ready = new HashMap<>();
    // Players whose next crossbow bolt explodes, with the hit it carries
    private final Map<UUID, Double> blastReady = new HashMap<>();
    // Players under Bulwark, until when in ms
    private final Map<UUID, Long> bulwark = new HashMap<>();

    GauntletAbilities(Plugin plugin, GauntletManager manager, GauntletRuns runs, GauntletBonuses bonuses) {
        this.plugin = plugin;
        this.manager = manager;
        this.runs = runs;
        this.bonuses = bonuses;
    }

    private GauntletData data() {
        return manager.data();
    }

    // Bulwark halves the hits the player takes while it lasts
    double guard(Player player) {
        Long until = bulwark.get(player.getUniqueId());
        return until != null && until > System.currentTimeMillis() ? 0.5 : 1.0;
    }

    // Everything a run left behind, when it ends
    void clear(Player player) {
        ready.remove(player.getUniqueId());
        blastReady.remove(player.getUniqueId());
        bulwark.remove(player.getUniqueId());
    }

    int rank(Player player, String gear) {
        return Math.min(data().extras().maxAbilityRank(), manager.profile(player).abilityRank(gear));
    }

    double damageShare(Ability ability, int rank) {
        return ability.damage() / 100 * (1 + data().setting("ability_rank_damage", 25) * (rank - 1) / 100);
    }

    double cooldown(Player player, Ability ability, int rank) {
        double cut = data().setting("ability_rank_cooldown", 8) * (rank - 1) / 100;
        double recovery = Math.min(MAX_RECOVERY, bonuses.extra(player, "recovery")) / 100;
        return Math.max(1, ability.cooldown() * Math.max(0.2, 1 - cut) * (1 - recovery));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (!player.isSneaking()) return;
        GauntletRun run = runs.runOf(player);
        Member member = runs.memberOf(player);
        if (run == null || member == null || member.down || run.state != GauntletRun.State.FIGHTING) return;
        ItemStack held = player.getInventory().getItemInMainHand();
        String gear = GauntletGear.gearId(held);
        if (gear == null || !data().extras().abilities().containsKey(gear)) {
            ItemStack off = player.getInventory().getItemInOffHand();
            String offGear = GauntletGear.gearId(off);
            if (offGear == null || !data().extras().abilities().containsKey(offGear) || !"shield".equals(kindOf(offGear))) return;
            gear = offGear;
            held = off;
        }
        Ability ability = data().extras().abilities().get(gear);
        long now = System.currentTimeMillis();
        Map<String, Long> mine = ready.computeIfAbsent(player.getUniqueId(), id -> new HashMap<>());
        long at = mine.getOrDefault(gear, 0L);
        if (at > now) {
            player.sendActionBar(TextUtils.parse("<red>" + ability.name() + " <gray>ready in <white>" + (int) Math.ceil((at - now) / 1000.0) + "s"));
            return;
        }
        // Only once it fires: on cooldown the click does what it always does (a raised
        // shield, a drawn bow)
        event.setCancelled(true);
        int rank = rank(player, gear);
        mine.put(gear, now + Math.round(cooldown(player, ability, rank) * 1000));
        double hit = hitOf(held) * damageShare(ability, rank);
        player.sendActionBar(TextUtils.parse("<gold><b>" + ability.name().toUpperCase() + "</b>"));
        cast(player, run, ability, hit);
        Metrics.event(player, "gauntlet_ability", "gauntlet", Metrics.kv("run", run.id, "floor", run.floor, "gear", gear,
                "kind", ability.kind(), "rank", rank));
    }

    private String kindOf(String gear) {
        GauntletData.Gear g = data().gear().get(gear);
        return g == null ? "" : g.kind();
    }

    // The weapon's own hit: 10 and its Sharpness (melee) or Power (ranged) bonus
    private static double hitOf(ItemStack weapon) {
        int stat = Math.max(ItemStats.level(weapon, "sharpness"), ItemStats.level(weapon, "power"));
        return CombatFormulas.BASE_DAMAGE + CombatFormulas.sharpnessBonus(stat);
    }

    private void cast(Player player, GauntletRun run, Ability ability, double hit) {
        switch (ability.kind()) {
            case "dash" -> dash(player, run, ability, hit);
            case "whirl" -> whirl(player, run, ability, hit);
            case "javelin" -> javelin(player, run, ability, hit);
            case "pound" -> pound(player, run, ability, hit);
            case "rain" -> rain(player, run, ability, hit);
            case "blast" -> {
                blastReady.put(player.getUniqueId(), hit);
                player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END, 1f, 0.6f);
                TextUtils.send(player, "<gold>Your next bolt explodes");
            }
            case "thunder" -> thunder(player, run, ability, hit);
            case "bulwark" -> bulwark(player, run, ability);
            default -> { }
        }
    }

    // ---- The abilities ----

    private void dash(Player player, GauntletRun run, Ability ability, double hit) {
        Location from = player.getLocation();
        Vector direction = from.getDirection().setY(0).normalize();
        player.setVelocity(direction.clone().multiply(1.8).setY(0.25));
        player.getWorld().playSound(from, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.4f);
        Location start = from.clone().add(0, 1, 0);
        Location end = start.clone().add(direction.clone().multiply(ability.radius()));
        for (LivingEntity mob : runMobsNear(run, start.clone().add(direction.clone().multiply(ability.radius() / 2)), ability.radius())) {
            if (distanceToSegment(mob.getLocation().add(0, 1, 0).toVector(), start.toVector(), end.toVector()) <= 1.8) {
                strike(player, mob, hit);
                mob.getWorld().spawnParticle(Particle.SWEEP_ATTACK, mob.getLocation().add(0, 1, 0), 1);
            }
        }
    }

    private void whirl(Player player, GauntletRun run, Ability ability, double hit) {
        Location at = player.getLocation();
        player.getWorld().playSound(at, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.7f);
        for (int i = 0; i < 12; i++) {
            double angle = Math.PI * 2 * i / 12;
            player.getWorld().spawnParticle(Particle.SWEEP_ATTACK, at.clone().add(Math.cos(angle) * 2, 1, Math.sin(angle) * 2), 1);
        }
        for (LivingEntity mob : runMobsNear(run, at, ability.radius())) strike(player, mob, hit);
    }

    private void javelin(Player player, GauntletRun run, Ability ability, double hit) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().normalize();
        player.getWorld().playSound(eye, Sound.ITEM_TRIDENT_THROW, 1f, 0.8f);
        Set<UUID> struck = new HashSet<>();
        for (double step = 1; step <= ability.radius(); step += 0.5) {
            Location point = eye.clone().add(direction.clone().multiply(step));
            if (point.getBlock().getType().isSolid()) break;
            if (step % 1 == 0) player.getWorld().spawnParticle(Particle.CRIT, point, 2, 0.05, 0.05, 0.05, 0);
            for (LivingEntity mob : runMobsNear(run, point, 1.2)) {
                if (struck.add(mob.getUniqueId())) strike(player, mob, hit);
            }
        }
    }

    // Up, then down hard: the slam lands when the player is back on the ground
    private void pound(Player player, GauntletRun run, Ability ability, double hit) {
        player.setVelocity(new Vector(0, 1.1, 0));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1f, 0.6f);
        new BukkitRunnable() {
            int ticks;

            @Override
            public void run() {
                ticks++;
                if (!player.isOnline() || runs.runOf(player) != run || ticks > 60) {
                    cancel();
                    return;
                }
                if (ticks == 10) player.setVelocity(new Vector(0, -1.6, 0));
                if (ticks > 10 && (((Entity) player).isOnGround() || ticks == 60)) {
                    Location at = player.getLocation();
                    player.setFallDistance(0);
                    player.getWorld().playSound(at, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1f, 0.8f);
                    player.getWorld().spawnParticle(Particle.EXPLOSION, at, 3, 1.5, 0.2, 1.5, 0);
                    for (LivingEntity mob : runMobsNear(run, at, ability.radius())) {
                        strike(player, mob, hit);
                        mob.setVelocity(mob.getVelocity().setY(0.8));
                    }
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    // 12 arrows over a second where the player looks, each on a mob in the area if any
    private void rain(Player player, GauntletRun run, Ability ability, double hit) {
        Location target = targetPoint(player, 30);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1f, 0.6f);
        new BukkitRunnable() {
            int arrows;

            @Override
            public void run() {
                if (!player.isOnline() || runs.runOf(player) != run || arrows >= 12) {
                    cancel();
                    return;
                }
                for (int i = 0; i < 3 && arrows < 12; i++, arrows++) {
                    List<LivingEntity> mobs = runMobsNear(run, target, ability.radius());
                    Location fall = mobs.isEmpty()
                            ? target.clone().add(ThreadLocalRandom.current().nextDouble(-ability.radius(), ability.radius()), 0,
                            ThreadLocalRandom.current().nextDouble(-ability.radius(), ability.radius()))
                            : mobs.get(ThreadLocalRandom.current().nextInt(mobs.size())).getLocation();
                    for (double y = 4; y > 0; y -= 1) target.getWorld().spawnParticle(Particle.CRIT, fall.clone().add(0, y, 0), 1, 0, 0, 0, 0);
                    target.getWorld().playSound(fall, Sound.ENTITY_ARROW_HIT, 0.5f, 1.2f);
                    if (!mobs.isEmpty()) {
                        for (LivingEntity mob : runMobsNear(run, fall, 0.8)) {
                            strike(player, mob, hit);
                            break;
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 5L);
    }

    private void thunder(Player player, GauntletRun run, Ability ability, double hit) {
        Location target = targetPoint(player, 30);
        target.getWorld().strikeLightningEffect(target);
        for (LivingEntity mob : runMobsNear(run, target, ability.radius())) {
            strike(player, mob, hit);
            mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2, true, false));
        }
    }

    private void bulwark(Player player, GauntletRun run, Ability ability) {
        bulwark.put(player.getUniqueId(), System.currentTimeMillis() + BULWARK_TICKS * 50L);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, 0.6f);
        player.getWorld().spawnParticle(Particle.ENCHANTED_HIT, player.getLocation().add(0, 1, 0), 30, 0.6, 0.8, 0.6, 0.1);
        for (LivingEntity mob : runMobsNear(run, player.getLocation(), ability.radius())) {
            if (mob instanceof Mob hunter) hunter.setTarget(player);
        }
        TextUtils.send(player, "<gold>Bulwark <gray>- half damage for " + BULWARK_TICKS / 20 + " seconds");
    }

    // ---- The Blast Bolt ----

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player) || !(event.getProjectile() instanceof Projectile bolt)) return;
        Double hit = blastReady.remove(player.getUniqueId());
        if (hit == null) return;
        bolt.setMetadata(BLAST_BOLT, new FixedMetadataValue(plugin, hit));
    }

    @EventHandler
    public void onBoltHit(ProjectileHitEvent event) {
        Projectile bolt = event.getEntity();
        if (!bolt.hasMetadata(BLAST_BOLT) || !(bolt.getShooter() instanceof Player player)) return;
        double hit = bolt.getMetadata(BLAST_BOLT).getFirst().asDouble();
        bolt.removeMetadata(BLAST_BOLT, plugin);
        GauntletRun run = runs.runOf(player);
        Ability ability = data().extras().abilities().get("crossbow");
        if (run == null || ability == null) return;
        Location at = bolt.getLocation();
        at.getWorld().spawnParticle(Particle.EXPLOSION, at, 2, 0.5, 0.5, 0.5, 0);
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
        for (LivingEntity mob : runMobsNear(run, at, ability.radius())) strike(player, mob, hit);
        if (bolt instanceof AbstractArrow) bolt.remove();
    }

    // ---- Helpers ----

    // The ability's hit on one of the run's mobs, with the run's bonuses, less its defence
    private void strike(Player player, LivingEntity mob, double hit) {
        if (mob.isDead()) return;
        MobData data = manager.registry().mobOf(mob);
        double dealt = Math.round(hit * runs.combat().runMultiplier(player, mob) - (data == null ? 0 : data.defence()));
        if (dealt <= 0) return;
        CustomHealth.apply(mob, dealt, player, manager.registry());
        mob.playHurtAnimation(0);
    }

    private static List<LivingEntity> runMobsNear(GauntletRun run, Location at, double radius) {
        List<LivingEntity> found = new ArrayList<>();
        if (at.getWorld() == null) return found;
        for (Entity entity : at.getWorld().getNearbyEntities(at, radius, radius, radius)) {
            if (entity instanceof LivingEntity living && run.mobs.contains(living.getUniqueId()) && !living.isDead()
                    && living.getLocation().distanceSquared(at) <= radius * radius * 1.5) {
                found.add(living);
            }
        }
        return found;
    }

    // The block the player looks at within range, or the point that far in the air
    private static Location targetPoint(Player player, double range) {
        RayTraceResult hit = player.rayTraceBlocks(range);
        if (hit != null) return hit.getHitPosition().toLocation(player.getWorld());
        return player.getEyeLocation().add(player.getEyeLocation().getDirection().multiply(range));
    }

    private static double distanceToSegment(Vector point, Vector a, Vector b) {
        Vector ab = b.clone().subtract(a);
        double t = ab.lengthSquared() == 0 ? 0 : Math.clamp(point.clone().subtract(a).dot(ab) / ab.lengthSquared(), 0, 1);
        return point.distance(a.clone().add(ab.multiply(t)));
    }

    // When a player's abilities are ready, for the forge and the action bar
    long readyIn(Player player, String gear) {
        Map<String, Long> mine = ready.get(player.getUniqueId());
        long at = mine == null ? 0 : mine.getOrDefault(gear, 0L);
        return Math.max(0, at - System.currentTimeMillis());
    }
}
