package org.charky.aurora.features.boss;

import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.features.gauntlet.GauntletBossAbilities;
import org.charky.aurora.features.gauntlet.GauntletData;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// A key boss with no code of its own, from boss_phases.yml (scripts/data/mobs/
// boss_phases.csv): the Gauntlet bosses' abilities, phase 2 below two thirds of its
// health and phase 3 below a third. Each phase calls adds of its minion from the spawner
// it was summoned at and brings the abilities listed for it; phase 3's cooldowns are
// PHASE_THREE of what they were
final class PhasedBoss implements BossAbilities {
    static final String FILE = "boss_phases.yml";
    private static final double PHASE_THREE = 0.7;
    private static final double RANGE = 32;
    // BossManager ticks four times a second, the abilities once
    private static final int TICKS_A_SECOND = 20 / BossManager.TICKS;

    private final Aurora plugin;
    private final GauntletBossAbilities engine;
    private final List<GauntletData.BossAbility> abilities;
    private final String minion;
    private final int adds;
    private int phase = 1;
    private int ticks;

    private PhasedBoss(Aurora plugin, List<GauntletData.BossAbility> abilities, String minion, int adds) {
        this.plugin = plugin;
        this.engine = new GauntletBossAbilities(plugin, plugin.getRegistry());
        this.abilities = abilities;
        this.minion = minion;
        this.adds = adds;
    }

    // The boss's phases from the file, null for a boss it does not list
    static PhasedBoss load(Aurora plugin, String mobId) {
        File file = new File(plugin.getDataFolder(), FILE);
        if (!file.exists()) {
            try {
                plugin.saveResource(FILE, false);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        ConfigurationSection boss = YamlConfiguration.loadConfiguration(file).getConfigurationSection("items." + mobId);
        if (boss == null) return null;
        List<GauntletData.BossAbility> abilities = new ArrayList<>();
        for (Map<?, ?> row : boss.getMapList("abilities")) {
            Object type = row.get("type");
            if (type == null) continue;
            abilities.add(new GauntletData.BossAbility(String.valueOf(type), number(row.get("cooldown"), 10),
                    number(row.get("phase"), 1)));
        }
        return new PhasedBoss(plugin, abilities, boss.getString("minion", ""), boss.getInt("adds", 0));
    }

    private static int number(Object value, int otherwise) {
        return value instanceof Number number ? Math.max(1, number.intValue()) : otherwise;
    }

    @Override
    public void tick(BossFight fight) {
        LivingEntity boss = fight.boss();
        double left = fight.healthRatio();
        while (phase < 3 && left <= (3 - phase) / 3.0) {
            phase++;
            enterPhase(fight);
        }
        if (++ticks % TICKS_A_SECOND != 0) return;
        Player target = nearest(fight);
        if (target == null) return;
        engine.tick(target, boss, abilities, 0, new GauntletBossAbilities.Fight() {
            @Override
            public boolean on() {
                return boss.isValid() && !boss.isDead();
            }

            @Override
            public void summon(int count) {
                callAdds(fight, count);
            }

            @Override
            public double incoming(Player player, double damage) {
                return damage;
            }
        }, phase, PHASE_THREE);
    }

    private void enterPhase(BossFight fight) {
        LivingEntity boss = fight.boss();
        List<String> gained = abilities.stream().filter(ability -> ability.phase() == phase).map(GauntletData.BossAbility::type).toList();
        Title title = Title.title(TextUtils.parse("<dark_red><b>PHASE " + phase),
                TextUtils.parse(gained.isEmpty() ? "<gray>The boss grows stronger"
                        : "<gray>New: <gold>" + String.join(", ", gained) + (phase == 3 ? " <gray>- faster abilities" : "")),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1500), Duration.ofMillis(300)));
        for (Player player : fight.playersWithin(RANGE * 1.5)) {
            player.showTitle(title);
            player.playSound(player.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.7f, phase == 3 ? 0.6f : 0.9f);
        }
        boss.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, boss.getLocation().add(0, 1, 0), 40, 0.8, 1, 0.8, 0.05);
        callAdds(fight, adds);
    }

    // Its minion, from the spawner the boss was summoned at, around it
    private void callAdds(BossFight fight, int count) {
        String spawner = fight.spawnerName();
        if (minion.isBlank() || spawner == null || count <= 0) return;
        Location centre = fight.boss().getLocation();
        for (int i = 0; i < count; i++) {
            double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
            Location at = centre.clone().add(Math.cos(angle) * 2.5, 0, Math.sin(angle) * 2.5);
            LivingEntity add = plugin.getSpawnerManager().spawnMob(minion, at, spawner);
            if (add != null) {
                at.getWorld().spawnParticle(Particle.SOUL, at.clone().add(0, 1, 0), 15, 0.3, 0.5, 0.3, 0.02);
                fight.aim(add, RANGE);
            }
        }
    }

    private static Player nearest(BossFight fight) {
        Location at = fight.boss().getLocation();
        Player best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Player player : fight.playersWithin(RANGE)) {
            double distance = player.getLocation().distanceSquared(at);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = player;
            }
        }
        return best;
    }

    @Override
    public void end(BossFight fight) {
        engine.forget(fight.boss().getUniqueId());
    }
}
