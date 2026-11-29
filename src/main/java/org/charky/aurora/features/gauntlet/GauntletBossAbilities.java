package org.charky.aurora.features.gauntlet;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SmallFireball;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.combat.MobDamage;
import org.charky.aurora.features.spawner.MobData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// What the Gauntlet's bosses do besides hitting (bosses.csv): each ability on its own
// cooldown, the first one half a cooldown into the fight, one at a time. Every one is
// shown before it lands, a ring of red dust or a roar, so it can be dodged:
//
//   slam    a ring on the ground, then a blow to everyone within SLAM_RADIUS, 1.5x a hit,
//           thrown back and up
//   volley  five arrows fanned at the player, each an arrow hit of the boss
//   charge  a roar, then a rush at the player; caught within CHARGE_REACH, 2x a hit
//   leap    a jump at the player, landing a blow within LEAP_RADIUS, 1.2x a hit
//   summon  the floor's other mobs called to its side
//   fireball three fireballs at the player, each a ranged hit (they set nothing alight)
//   blink   a swirl of portal dust, then it steps behind the player; still close, 1.5x a hit
//   sonic   a charge that lights the line to the player, then a blast down it, 2.5x a
//           hit if the boss can still see them within SONIC_RANGE
//   pools   three pools of poison dust around the player; standing in one for the next
//           5 seconds takes 0.4x a hit every half second
//   nova    a ring of 16 arrows outward all around the boss
//   meteor  five red rings near the player, then a blast in each, 1.2x a hit within 2.5
//   pull    a roar, then the player is dragged to the boss; still close, 1.2x a hit
//
// An ability can come in a later phase (bosses.csv phase2 and phase3): phase 2 below two
// thirds of the boss's health, phase 3 below a third, where every cooldown is shorter
//
// A hit is the boss's own melee hit on the player's armour (MobDamage), through the
// run's Evasion and Iron Skin
public class GauntletBossAbilities {
    private static final double SLAM_RADIUS = 5;
    private static final double LEAP_RADIUS = 4;
    private static final double CHARGE_REACH = 3;
    private static final double SONIC_RANGE = 15;
    private static final Particle.DustOptions WARNING = new Particle.DustOptions(Color.fromRGB(0xFF3030), 1.6f);

    // The run a boss fights in: whether it is still on, calling help, and the run's
    // own say on a hit (Evasion, Iron Skin)
    public interface Fight {
        boolean on();

        void summon(int count);

        double incoming(Player player, double damage);
    }

    private final Plugin plugin;
    private final DataRegistry registry;
    // When each boss may use each ability next
    private final Map<UUID, Map<String, Long>> ready = new HashMap<>();

    public GauntletBossAbilities(Plugin plugin, DataRegistry registry) {
        this.plugin = plugin;
        this.registry = registry;
    }

    // Every second while a boss lives, with only the first phase's abilities
    public void tick(Player player, LivingEntity boss, List<GauntletData.BossAbility> abilities, int floor, Fight fight) {
        tick(player, boss, abilities, floor, fight, 1, 1);
    }

    // Every second while a boss lives: the abilities of its phase and the ones before.
    // From phase 3 cooldowns are phaseThree times what they were
    public void tick(Player player, LivingEntity boss, List<GauntletData.BossAbility> abilities, int floor, Fight fight,
                     int phase, double phaseThree) {
        if (abilities.isEmpty()) return;
        long now = System.currentTimeMillis();
        double scale = phase >= 3 ? Math.clamp(phaseThree, 0.1, 1) : 1;
        Map<String, Long> next = ready.computeIfAbsent(boss.getUniqueId(), k -> new HashMap<>());
        for (GauntletData.BossAbility ability : abilities) {
            if (ability.phase() > phase) continue;
            long cooldown = Math.round(ability.cooldown() * 1000L * scale);
            Long at = next.get(ability.type());
            if (at == null) {
                next.put(ability.type(), now + cooldown / 2);
                continue;
            }
            if (now < at) continue;
            next.put(ability.type(), now + cooldown);
            use(ability.type(), player, boss, floor, fight);
            return;
        }
    }

    public void forget(UUID boss) {
        ready.remove(boss);
    }

    private void use(String type, Player player, LivingEntity boss, int floor, Fight fight) {
        switch (type) {
            case "slam" -> slam(player, boss, fight);
            case "volley" -> volley(player, boss);
            case "charge" -> charge(player, boss, fight);
            case "leap" -> leap(player, boss, fight);
            case "fireball" -> fireball(player, boss);
            case "blink" -> blink(player, boss, fight);
            case "sonic" -> sonic(player, boss, fight);
            case "pools" -> pools(player, boss, fight);
            case "nova" -> nova(boss);
            case "meteor" -> meteor(player, boss, fight);
            case "pull" -> pull(player, boss, fight);
            case "summon" -> {
                boss.getWorld().spawnParticle(Particle.SOUL, boss.getLocation().add(0, 1, 0), 30, 1, 1, 1, 0.02);
                fight.summon(2 + floor / 20);
            }
            default -> {
            }
        }
    }

    private void slam(Player player, LivingEntity boss, Fight fight) {
        ring(boss.getLocation(), SLAM_RADIUS);
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1f, 0.6f);
        later(20, () -> {
            if (!fight.on() || !boss.isValid()) return;
            Location at = boss.getLocation();
            at.getWorld().spawnParticle(Particle.EXPLOSION, at, 6, SLAM_RADIUS / 2, 0.2, SLAM_RADIUS / 2, 0);
            at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.8f);
            blowAround(player, boss, at, SLAM_RADIUS, 1.5, 1.2, fight);
        });
    }

    private void volley(Player player, LivingEntity boss) {
        Location eyes = boss.getEyeLocation();
        Vector aim = player.getEyeLocation().toVector().subtract(eyes.toVector()).normalize();
        boss.getWorld().playSound(eyes, Sound.ENTITY_SKELETON_SHOOT, 1f, 0.7f);
        for (int i = -2; i <= 2; i++) {
            Vector direction = aim.clone().rotateAroundY(Math.toRadians(i * 8)).multiply(1.7);
            Arrow arrow = boss.launchProjectile(Arrow.class, direction);
            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        }
    }

    private void charge(Player player, LivingEntity boss, Fight fight) {
        boss.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, boss.getLocation().add(0, boss.getHeight(), 0), 8, 0.5, 0.3, 0.5, 0);
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1f, 1.2f);
        later(15, () -> {
            if (!fight.on() || !boss.isValid() || !player.isOnline()) return;
            Vector rush = player.getLocation().toVector().subtract(boss.getLocation().toVector()).setY(0);
            if (rush.lengthSquared() < 0.01) return;
            boss.setVelocity(rush.normalize().multiply(1.8).setY(0.3));
            later(10, () -> {
                if (!fight.on() || !boss.isValid() || !player.isOnline() || !player.getWorld().equals(boss.getWorld())) return;
                if (player.getLocation().distance(boss.getLocation()) <= CHARGE_REACH) {
                    hit(player, boss, 2.0, fight);
                    throwBack(player, boss.getLocation(), 1.4);
                }
            });
        });
    }

    private void leap(Player player, LivingEntity boss, Fight fight) {
        Vector jump = player.getLocation().toVector().subtract(boss.getLocation().toVector());
        double distance = Math.min(12, jump.length());
        if (distance < 0.5) return;
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_GOAT_LONG_JUMP, 1f, 0.6f);
        boss.setVelocity(jump.setY(0).normalize().multiply(distance * 0.12).setY(1.0));
        later(25, () -> {
            if (!fight.on() || !boss.isValid()) return;
            Location at = boss.getLocation();
            ring(at, LEAP_RADIUS);
            at.getWorld().spawnParticle(Particle.EXPLOSION, at, 3, 1, 0.2, 1, 0);
            at.getWorld().playSound(at, Sound.ENTITY_IRON_GOLEM_DAMAGE, 1f, 0.5f);
            blowAround(player, boss, at, LEAP_RADIUS, 1.2, 0.9, fight);
        });
    }

    private void fireball(Player player, LivingEntity boss) {
        Location eyes = boss.getEyeLocation();
        Vector aim = player.getEyeLocation().toVector().subtract(eyes.toVector()).normalize();
        boss.getWorld().playSound(eyes, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.8f);
        for (int i = -1; i <= 1; i++) {
            SmallFireball ball = boss.launchProjectile(SmallFireball.class, aim.clone().rotateAroundY(Math.toRadians(i * 10)).multiply(1.2));
            ball.setIsIncendiary(false);
        }
    }

    private void blink(Player player, LivingEntity boss, Fight fight) {
        boss.getWorld().spawnParticle(Particle.PORTAL, boss.getLocation().add(0, 1, 0), 60, 0.5, 1, 0.5, 0.5);
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_ENDERMAN_STARE, 0.8f, 1.4f);
        later(12, () -> {
            if (!fight.on() || !boss.isValid() || !player.isOnline() || !player.getWorld().equals(boss.getWorld())) return;
            Vector behind = player.getLocation().getDirection().setY(0);
            if (behind.lengthSquared() < 0.01) behind = new Vector(0, 0, 1);
            Location to = player.getLocation().clone().subtract(behind.normalize().multiply(2));
            to.setDirection(player.getLocation().toVector().subtract(to.toVector()));
            boss.teleport(to);
            boss.getWorld().playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.8f);
            later(10, () -> {
                if (!fight.on() || !boss.isValid() || !player.isOnline() || !player.getWorld().equals(boss.getWorld())) return;
                if (player.getLocation().distance(boss.getLocation()) <= CHARGE_REACH) hit(player, boss, 1.5, fight);
            });
        });
    }

    private void sonic(Player player, LivingEntity boss, Fight fight) {
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WARDEN_SONIC_CHARGE, 1.5f, 1f);
        for (int tick = 0; tick < 30; tick += 6) {
            later(tick, () -> {
                if (fight.on() && boss.isValid() && player.isOnline() && player.getWorld().equals(boss.getWorld())) line(boss, player, Particle.CRIT);
            });
        }
        later(34, () -> {
            if (!fight.on() || !boss.isValid() || !player.isOnline() || !player.getWorld().equals(boss.getWorld())) return;
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 2f, 1f);
            line(boss, player, Particle.SONIC_BOOM);
            if (player.getLocation().distance(boss.getLocation()) <= SONIC_RANGE && boss.hasLineOfSight(player)) {
                hit(player, boss, 2.5, fight);
                throwBack(player, boss.getLocation(), 1.0);
            }
        });
    }

    private static final Particle.DustOptions POISON = new Particle.DustOptions(Color.fromRGB(0x5BBF3A), 1.4f);

    private void pools(Player player, LivingEntity boss, Fight fight) {
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WITCH_THROW, 1f, 0.6f);
        List<Location> spots = new ArrayList<>();
        Location at = player.getLocation();
        spots.add(at.clone());
        for (int i = 0; i < 2; i++) {
            double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
            spots.add(at.clone().add(Math.cos(angle) * 3, 0, Math.sin(angle) * 3));
        }
        for (int tick = 0; tick <= 100; tick += 10) {
            boolean harms = tick >= 20;
            later(tick, () -> {
                if (!fight.on() || !boss.isValid()) return;
                for (Location spot : spots) {
                    spot.getWorld().spawnParticle(Particle.DUST, spot.clone().add(0, 0.2, 0), 12, 0.8, 0.05, 0.8, 0, POISON);
                    if (harms && player.isOnline() && player.getWorld().equals(spot.getWorld())
                            && player.getLocation().distance(spot) <= 1.5) {
                        hit(player, boss, 0.4, fight);
                    }
                }
            });
        }
    }

    private void nova(LivingEntity boss) {
        Location eyes = boss.getEyeLocation();
        boss.getWorld().playSound(eyes, Sound.ENTITY_SKELETON_SHOOT, 1.2f, 0.5f);
        for (int i = 0; i < 16; i++) {
            double angle = Math.PI * 2 * i / 16;
            Vector direction = new Vector(Math.cos(angle), 0.05, Math.sin(angle)).multiply(1.4);
            Arrow arrow = boss.launchProjectile(Arrow.class, direction);
            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        }
    }

    private void meteor(Player player, LivingEntity boss, Fight fight) {
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_BLAZE_AMBIENT, 1.2f, 0.5f);
        Location at = player.getLocation();
        List<Location> spots = new ArrayList<>();
        spots.add(at.clone());
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 4; i++) spots.add(at.clone().add(random.nextDouble(-4, 4), 0, random.nextDouble(-4, 4)));
        for (Location spot : spots) ring(spot, 2.5);
        later(15, () -> {
            for (Location spot : spots) ring(spot, 2.5);
        });
        later(30, () -> {
            if (!fight.on() || !boss.isValid()) return;
            boolean struck = false;
            for (Location spot : spots) {
                spot.getWorld().spawnParticle(Particle.EXPLOSION, spot, 2, 0.5, 0.2, 0.5, 0);
                spot.getWorld().spawnParticle(Particle.FLAME, spot, 20, 1, 0.3, 1, 0.05);
                spot.getWorld().playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.1f);
                if (!struck && player.isOnline() && player.getWorld().equals(spot.getWorld()) && player.getLocation().distance(spot) <= 2.5) {
                    hit(player, boss, 1.2, fight);
                    struck = true;
                }
            }
        });
    }

    private void pull(Player player, LivingEntity boss, Fight fight) {
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_EVOKER_PREPARE_WOLOLO, 1f, 0.6f);
        boss.getWorld().spawnParticle(Particle.REVERSE_PORTAL, boss.getLocation().add(0, 1, 0), 60, 1.5, 1, 1.5, 0.05);
        later(15, () -> {
            if (!fight.on() || !boss.isValid() || !player.isOnline() || !player.getWorld().equals(boss.getWorld())) return;
            Vector toward = boss.getLocation().toVector().subtract(player.getLocation().toVector());
            double distance = toward.length();
            if (distance < 1 || distance > SONIC_RANGE * 1.5) return;
            line(boss, player, Particle.REVERSE_PORTAL);
            player.setVelocity(toward.normalize().multiply(Math.min(2.2, distance * 0.25)).setY(0.4));
            later(12, () -> {
                if (!fight.on() || !boss.isValid() || !player.isOnline() || !player.getWorld().equals(boss.getWorld())) return;
                if (player.getLocation().distance(boss.getLocation()) <= CHARGE_REACH) hit(player, boss, 1.2, fight);
            });
        });
    }

    // Dots from the boss's eyes to the player's
    private static void line(LivingEntity boss, Player player, Particle particle) {
        Location from = boss.getEyeLocation();
        Vector step = player.getEyeLocation().toVector().subtract(from.toVector());
        double length = Math.min(SONIC_RANGE, step.length());
        if (length < 0.5) return;
        step.normalize();
        for (double along = 1; along <= length; along += particle == Particle.SONIC_BOOM ? 2 : 0.8) {
            from.getWorld().spawnParticle(particle, from.clone().add(step.clone().multiply(along)), 1, 0, 0, 0, 0);
        }
    }

    // The player, if close enough, takes the blow and is thrown back
    private void blowAround(Player player, LivingEntity boss, Location at, double radius, double times, double throwPower, Fight fight) {
        if (!player.isOnline() || !player.getWorld().equals(at.getWorld()) || player.getLocation().distance(at) > radius) return;
        hit(player, boss, times, fight);
        throwBack(player, at, throwPower);
    }

    private void hit(Player player, LivingEntity boss, double times, Fight fight) {
        MobData mob = registry.mobOf(boss);
        double damage = mob == null ? 4.0 : MobDamage.dealt(mob, player, false) * times;
        damage = fight.incoming(player, damage);
        if (damage > 0) player.damage(damage);
    }

    private static void throwBack(Player player, Location from, double power) {
        Vector away = player.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (away.lengthSquared() < 0.01) away = new Vector(0, 0, 1);
        player.setVelocity(away.normalize().multiply(power).setY(0.5 + power * 0.2));
    }

    private static void ring(Location centre, double radius) {
        for (int i = 0; i < 32; i++) {
            double angle = Math.PI * 2 * i / 32;
            Location dot = centre.clone().add(Math.cos(angle) * radius, 0.2, Math.sin(angle) * radius);
            centre.getWorld().spawnParticle(Particle.DUST, dot, 2, 0.1, 0, 0.1, 0, WARNING);
        }
    }

    private void later(long ticks, Runnable task) {
        plugin.getServer().getScheduler().runTaskLater(plugin, task, ticks);
    }
}
