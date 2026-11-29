package org.charky.aurora.features.gauntlet;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.persistence.PersistentDataType;
import org.charky.aurora.common.util.DataKeys;
import org.charky.aurora.core.database.MetricStore;
import org.charky.aurora.features.gauntlet.GauntletRun.Member;
import org.charky.aurora.features.metrics.Metrics;

import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;

// The Gauntlet's side of the play metrics: a row for every floor a run fights and every
// player's run (metrics.db's gauntlet_floors and gauntlet_runs), and the mob or cause of
// a blow, for what downed or ended a player
final class GauntletMetrics {
    private GauntletMetrics() {
    }

    // The floor being fought ended: cleared, or the run ended on it
    static void floor(GauntletManager manager, GauntletRun run, boolean cleared, boolean fast) {
        if (run.floorStarted == 0) return;
        GauntletData data = manager.data();
        GauntletData.Floor floor = data.floor(run.floor);
        GauntletData.Theme theme = data.theme(run.floor);
        Metrics.gauntletFloor(new MetricStore.GauntletFloorRow(run.id, run.floor, System.currentTimeMillis(), run.statFloor(),
                theme == null ? "" : theme.name(), run.mutator == null ? "" : run.mutator.id(), floor != null && floor.boss(),
                run.secret, run.members.size(), run.heat, run.floorMobs, run.floorElites, run.floorChampion,
                (System.currentTimeMillis() - run.floorStarted) / 1000.0, fast, run.floorDowns, run.floorDamage, cleared));
        run.floorDowns = 0;
        run.floorDamage = 0;
    }

    // A player's run as it ended for them, with everything they ran it with
    static void run(GauntletManager manager, Player player, GauntletRun run, Member member, GauntletRuns.End why, int banked,
                    int cleared) {
        GauntletProfile profile = manager.profile(player);
        StringJoiner relics = new StringJoiner("|");
        profile.equippedRelics().forEach(relics::add);
        Metrics.gauntletRun(new MetricStore.GauntletRunRow(run.id, player.getUniqueId(), run.started, System.currentTimeMillis(),
                run.startFloor, run.floor, cleared, member.bestBefore, run.heat, run.hardFloor, run.partySize,
                why.name().toLowerCase(), member.killer == null ? "" : member.killer, run.shards, banked, member.cores,
                member.kills, member.eliteKills, run.bossKills, run.fastClears, member.bestCombo, member.downs, member.damageTaken,
                member.spent, join(member.boons), relics.toString(), profile.activePet() == null ? "" : profile.activePet(),
                String.join("|", member.charms), profile.stat(GauntletPrestige.STAT), join(profile.gear), join(profile.talents),
                join(profile.abilities), join(profile.infusions)));
    }

    // "a=1|b=2", sorted
    static String join(Map<String, Integer> values) {
        StringJoiner out = new StringJoiner("|");
        new TreeMap<>(values).forEach((key, value) -> out.add(key + "=" + value));
        return out.toString();
    }

    // What dealt a blow: an Aurora mob's base id, "player", or the cause (fall, void, lava)
    static String cause(EntityDamageEvent event) {
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity shooter) damager = shooter;
            if (damager instanceof Player) return "player";
            String mob = damager.getPersistentDataContainer().get(DataKeys.MOB_KEY, PersistentDataType.STRING);
            if (mob != null) return GauntletData.baseMobId(mob);
            return damager.getType().name().toLowerCase();
        }
        return event.getCause().name().toLowerCase();
    }
}
