package org.charky.aurora.features.mine;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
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
