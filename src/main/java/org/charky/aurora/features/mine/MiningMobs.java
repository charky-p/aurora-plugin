package org.charky.aurora.features.mine;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.util.DataKeys;
import org.charky.aurora.features.combat.CustomHealth;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.spawner.SpawnerManager;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// Mining a block may wake one of its zone's mobs: it bursts out of the rock where the
// block was, and killing it pays its usual drops BONUS_ROLLS times over (MobDeathListener).
// Luck makes it likelier. One at a time per player, and it leaves if not killed soon
public class MiningMobs {
    // 1 in 300 blocks, each point of Luck a twentieth more
    static final double CHANCE = 1.0 / 300;
    static final double LUCK_BONUS = 0.05;
    public static final int BONUS_ROLLS = 3;
    private static final long LIFETIME_TICKS = 60 * 20L;
    // The Storm boss: what an Aurora Storm leaves behind for everyone who mined in it, a
    // mob of the zone they were mining, STORM_HEALTH times as tough and half as big again,
    // paying STORM_ROLLS times its loot and STORM_REWARD times its XP and Coins
    // (MobDeathListener). Gone after STORM_LIFETIME_TICKS if not killed
    public static final double STORM_HEALTH = 20;
    public static final int STORM_ROLLS = 10;
    public static final double STORM_REWARD = 10;
    private static final long STORM_LIFETIME_TICKS = 2 * 60 * 20L;
    // The zone each player last mined in during this storm, cleared when it ends
    private final Map<UUID, String> stormZones = new HashMap<>();

    private final Plugin plugin;
    private final DataRegistry registry;
    private final SpawnerManager spawners;
    // The one each player has out, so mining fast never fills a mine with them
    private final Map<UUID, UUID> out = new HashMap<>();
    // How many times as often right now, more during an Aurora Storm
    private java.util.function.DoubleSupplier boost = () -> 1.0;

    public void setBoost(java.util.function.DoubleSupplier boost) {
        this.boost = boost;
    }

    public MiningMobs(Plugin plugin, DataRegistry registry, SpawnerManager spawners) {
        this.plugin = plugin;
        this.registry = registry;
        this.spawners = spawners;
    }

    // After a block of the mine was broken: maybe a mob of its zone jumps out
    public void rolled(Player player, String blockId, Block where, int luck) {
        if (boost.getAsDouble() > 1) {
            List<String> mined = registry.getZoneSources().zonesOfBlock(blockId);
            if (!mined.isEmpty()) stormZones.put(player.getUniqueId(), mined.getFirst());
        }
        UUID current = out.get(player.getUniqueId());
        if (current != null && Bukkit.getEntity(current) instanceof LivingEntity alive && alive.isValid()) return;
        if (ThreadLocalRandom.current().nextDouble() >= chance(luck) * boost.getAsDouble()) return;

        List<String> zones = registry.getZoneSources().zonesOfBlock(blockId);
        if (zones.isEmpty()) return;
        List<String> mobs = registry.getZoneSources().mobsOfZone(zones.getFirst());
        if (mobs.isEmpty()) return;

        String mobId = mobs.get(ThreadLocalRandom.current().nextInt(mobs.size()));
        Location at = where.getLocation().add(0.5, 0, 0.5);
        LivingEntity mob = spawners.spawnMiningMob(mobId, at);
        if (mob == null) return;

        out.put(player.getUniqueId(), mob.getUniqueId());
        at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, 0.5, 0), 40, 0.4, 0.4, 0.4, dust(where));
        at.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, at.clone().add(0, 0.5, 0), 8, 0.3, 0.3, 0.3, 0.02);
        at.getWorld().playSound(at, Sound.ENTITY_EVOKER_PREPARE_SUMMON, 0.8f, 1.4f);
        player.sendActionBar(TextUtils.parse("<bad><b>!</b> ").append(registry.getMob(mobId).displayName())
                .append(TextUtils.parse(" <gray>burst out of the rock, <action>kill it for bonus loot")));

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (mob.isValid()) {
                mob.getWorld().spawnParticle(Particle.POOF, mob.getLocation().add(0, 0.5, 0), 15, 0.3, 0.3, 0.3, 0.02);
                mob.remove();
            }
            out.remove(player.getUniqueId(), mob.getUniqueId());
        }, LIFETIME_TICKS);
    }

    // When an Aurora Storm ends: everyone online who mined in it meets a Storm boss of the
    // zone they mined in last, beside them
    public void stormEnded() {
        for (Map.Entry<UUID, String> entry : stormZones.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) continue;
            List<String> mobs = registry.getZoneSources().mobsOfZone(entry.getValue());
            if (mobs.isEmpty()) continue;
            String mobId = mobs.get(ThreadLocalRandom.current().nextInt(mobs.size()));
            Location at = player.getLocation().add(player.getLocation().getDirection().setY(0).normalize().multiply(3));
            LivingEntity boss = spawners.spawnMiningMob(mobId, at);
            if (boss == null) continue;
            boss.getPersistentDataContainer().set(DataKeys.STORM_BOSS_KEY, PersistentDataType.BYTE, (byte) 1);
            CustomHealth.scale(boss, STORM_HEALTH, registry);
            boss.setGlowing(true);
            org.bukkit.attribute.AttributeInstance scale = boss.getAttribute(org.bukkit.attribute.Attribute.SCALE);
            if (scale != null) scale.setBaseValue(scale.getBaseValue() * 1.5);
            at.getWorld().strikeLightningEffect(at);
            at.getWorld().spawnParticle(Particle.END_ROD, at.clone().add(0, 1, 0), 60, 0.6, 1.2, 0.6, 0.05);
            player.showTitle(net.kyori.adventure.title.Title.title(TextUtils.parse("<gradient:#7F7FD5:#91EAE4><b>STORM BOSS"),
                    TextUtils.parse("<gray>The storm left something behind: <white>x" + STORM_ROLLS + " loot")));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (boss.isValid()) {
                    boss.getWorld().spawnParticle(Particle.POOF, boss.getLocation().add(0, 0.5, 0), 25, 0.4, 0.4, 0.4, 0.02);
                    boss.remove();
                }
            }, STORM_LIFETIME_TICKS);
        }
        stormZones.clear();
    }

    public static boolean isStormBoss(LivingEntity entity) {
        return entity.getPersistentDataContainer().has(DataKeys.STORM_BOSS_KEY, PersistentDataType.BYTE);
    }

    // What the burst looks like: the block it came from, the one under it once that is air
    private static org.bukkit.block.data.BlockData dust(Block where) {
        for (Block block : List.of(where, where.getRelative(org.bukkit.block.BlockFace.DOWN))) {
            if (!block.getType().isAir()) return block.getBlockData();
        }
        return org.bukkit.Material.STONE.createBlockData();
    }

    static double chance(int luck) {
        return CHANCE * (1 + Math.max(0, luck) * LUCK_BONUS);
    }
}
