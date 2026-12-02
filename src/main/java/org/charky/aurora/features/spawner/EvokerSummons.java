package org.charky.aurora.features.spawner;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Vex;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataType;
import org.charky.aurora.common.util.DataKeys;
import org.charky.aurora.core.DataRegistry;

// One of our evokers summons its own vexes, not vanilla ones: the mob "<evoker id>_vex"
// (quarry_evoker -> quarry_evoker_vex) with its health, defence and attack. They are tagged
// SUMMONED so their kills pay nothing, and live LIFETIME ticks like vanilla's. Its fangs
// already bite as the evoker itself (CombatListener)
public class EvokerSummons implements Listener {
    public static final String SUFFIX = "_vex";
    private static final int LIFETIME = 20 * 30;

    private final DataRegistry registry;
    private final SpawnerManager spawners;

    public EvokerSummons(DataRegistry registry, SpawnerManager spawners) {
        this.registry = registry;
        this.spawners = spawners;
    }

    @EventHandler(ignoreCancelled = true)
    public void onSummon(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.SPELL || !(event.getEntity() instanceof Vex vex)) return;
        Mob summoner = vex.getSummoner();
        if (summoner == null) return;
        String evoker = summoner.getPersistentDataContainer().get(DataKeys.MOB_KEY, PersistentDataType.STRING);
        // A vanilla evoker keeps vanilla vexes
        if (evoker == null) return;
        event.setCancelled(true);
        if (!registry.hasMob(evoker + SUFFIX)) return;
        LivingEntity spawned = spawners.spawnSummon(evoker + SUFFIX, vex.getLocation());
        if (!(spawned instanceof Vex ours)) return;
        ours.setSummoner(summoner);
        ours.setLimitedLifetime(true);
        ours.setLimitedLifetimeTicks(LIFETIME);
        if (summoner.getTarget() != null) ours.setTarget(summoner.getTarget());
    }
}
