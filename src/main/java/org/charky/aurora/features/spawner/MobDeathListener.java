package org.charky.aurora.features.spawner;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.charky.aurora.common.loot.MenuItem;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.common.util.DataKeys;
import org.charky.aurora.common.util.ItemStats;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.mine.MiningMobs;
import org.charky.aurora.features.player.Prestige;
import org.charky.aurora.features.wisp.WispManager;
import org.charky.aurora.features.armory.ArmoryManager;
import org.charky.aurora.features.player.BackpackManager;
import org.charky.aurora.features.metrics.MetricsManager;
import org.charky.aurora.features.collection.CollectionManager;
import org.charky.aurora.features.player.Essence;
import org.charky.aurora.features.player.LevelManager;
import org.charky.aurora.features.player.PlayerManager;
import org.charky.aurora.features.player.ScoreboardManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.charky.aurora.features.booster.Boosters;

public class MobDeathListener implements Listener {
    private static final long MIN_KILL_XP = 10;
    private final Aurora plugin;
    private final DataRegistry registry;
    private final BackpackManager backpackManager;
    private final ArmoryManager armoryManager;
    private final PlayerManager players;
    private final ScoreboardManager scoreboard;
    private final LevelManager levels;
    private final CollectionManager collections;
    private final MetricsManager metrics;

    public MobDeathListener(Aurora plugin) {
        this.plugin = plugin;
        this.registry = plugin.getRegistry();
        this.backpackManager = plugin.getBackpackManager();
        this.armoryManager = plugin.getArmoryManager();
        this.players = plugin.getPlayerManager();
        this.scoreboard = plugin.getScoreboardManager();
        this.levels = plugin.getLevelManager();
        this.collections = plugin.getCollectionManager();
        this.metrics = plugin.getMetricsManager();
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();

        // Clearing a player's drops deletes their whole inventory, vanilla handles them
        if (victim instanceof Player) return;

        // Clear drops for all mobs
        event.getDrops().clear();
        event.setDroppedExp(0);

        // Spawner key implies it was spawned by a custom spawner
        String spawnerName = victim.getPersistentDataContainer().get(
                DataKeys.SPAWNER_KEY,
                PersistentDataType.STRING
        );
        // The gauntlet pays for its own kills, see RunManager, and summons pay nothing
        if (spawnerName == null || spawnerName.equals(SpawnerManager.GAUNTLET) || spawnerName.equals(SpawnerManager.SUMMONED)) return;

        Player killer = victim.getKiller();
        if (killer == null) return;

        String mobId = victim.getPersistentDataContainer().get(DataKeys.MOB_KEY, PersistentDataType.STRING);
        if (mobId == null || !registry.hasMob(mobId)) return;

        ItemStack weapon = killer.getInventory().getItemInMainHand();
        players.addKill(killer);
        // A kill pays sqrt(health) * 2 XP so kills stay ahead of blocks without exploding at high HP
        long killXp = Math.max(MIN_KILL_XP, Math.round(Math.sqrt(registry.getMob(mobId).health()) * 2.0));
        // A Storm boss pays MiningMobs.STORM_REWARD times as much
        boolean stormBoss = MiningMobs.isStormBoss(victim);
        long base = Math.round(killXp * plugin.getStorms().multiplier() * (stormBoss ? MiningMobs.STORM_REWARD : 1));
        WispManager wisps = plugin.getWispManager();
        // A personal booster adds its % to the pets', a global one multiplies the lot
        Boosters boosters = plugin.getBoosters();
        UUID uuid = killer.getUniqueId();
        long xp = Math.round(base * ((wisps.bonus(uuid, "xp_boost") + boosters.personal(uuid, "xp")) / 100
                + plugin.getPrestigeTokens().multiplier(killer.getUniqueId())) * boosters.multiplier("xp"));
        double coins = base * Prestige.COINS_PER_XP * ((wisps.bonus(uuid, "coin_boost") + boosters.personal(uuid, "coins")) / 100
                + plugin.getPrestigeTokens().multiplier(killer.getUniqueId())) * boosters.multiplier("coins");
        levels.addXp(killer, xp);
        players.addCoins(killer, coins);
        // Same roll as mining, with the sword's Luck
        int luck = ItemStats.level(weapon, "luck");
        Essence.roll(killer, luck, wisps.bonus(uuid, "essence_boost") + boosters.personal(uuid, "essence"),
                boosters.multiplier("essence"), players);
        scoreboard.updateBoard(killer);

        // Resources stack in the backpack, gear is unlocked in the Armory
        int looting = ItemStats.level(weapon, "looting");
        int density = registry.getMob(mobId).density();
        if (looting < density) {
            killer.sendActionBar(Component.text("Requires Looting " + density, NamedTextColor.RED, TextDecoration.BOLD));
        }
        List<MenuItem> mobDrops = new ArrayList<>();
        // One out of a mined block drops its loot a few times over
        boolean mining = SpawnerManager.MINING.equals(spawnerName);
        int rolls = stormBoss ? MiningMobs.STORM_ROLLS : mining ? MiningMobs.BONUS_ROLLS : 1;
        for (int roll = 0; roll < rolls; roll++) {
            for (MenuItem drop : registry.getMobDrops(mobId, looting, luck)) {
                if (registry.isResource(drop.getId())) mobDrops.add(drop);
                else armoryManager.handleDrop(killer, drop.getId());
            }
        }
        if (rolls > 1 && !mobDrops.isEmpty()) killer.sendMessage(TextUtils.parse((stormBoss ? "<gradient:#7F7FD5:#91EAE4><b>STORM LOOT!</b>"
                : "<action><b>BONUS LOOT!</b>") + " <gray>x" + rolls + " drops"));

        backpackManager.get(killer.getUniqueId()).collect(killer, mobDrops);
        // What it gave, unless the Looting warning above is showing
        if (looting >= density) players.showGain(killer, xp, coins, mobDrops);
        collections.add(killer, mobDrops);
        metrics.killed(killer, mobId, mobDrops, looting < density);
        if (plugin.getQuests() != null) plugin.getQuests().killed(killer, mobId);
    }
}