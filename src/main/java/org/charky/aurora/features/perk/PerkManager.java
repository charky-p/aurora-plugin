package org.charky.aurora.features.perk;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.core.database.Database;
import org.charky.aurora.core.database.PerkStore;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;
import org.charky.aurora.features.player.ScoreboardManager;
import org.charky.aurora.common.util.Swaps;
import org.charky.aurora.features.loadout.LoadoutData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;

// The perk levels each player has bought, and what those levels do
public class PerkManager implements Listener, LoadoutData {
    // Ten hearts, what every player has before Vitality
    private static final double BASE_HEALTH = 20.0;

    private final Aurora plugin;
    private final Database db;
    private final PerkStore store;
    private final PlayerManager players;
    private final ScoreboardManager scoreboard;
    private final Map<UUID, Map<String, Integer>> levels;
    // Where else a perk is had: the Gauntlet gives Dash and Double Jump of its own in its
    // world, from its starting kit and talents
    private BiPredicate<Player, Perk> giver = (player, perk) -> false;

    public PerkManager(Aurora plugin, Database db, PerkStore store, PlayerManager players, ScoreboardManager scoreboard) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.players = players;
        this.scoreboard = scoreboard;
        this.levels = store.loadAll();
    }

    public int level(Player player, Perk perk) {
        return levels.getOrDefault(player.getUniqueId(), Map.of()).getOrDefault(perk.id(), 0);
    }

    // A crit doubles a mined block's drops, one roll a block
    public boolean rollCrit(Player player) {
        return ThreadLocalRandom.current().nextInt(100) < level(player, Perk.CRIT_RATE);
    }

    public boolean hasKeyring(Player player) {
        return level(player, Perk.KEYRING) > 0;
    }

    // A saved count that is not a perk, like how far the Overworld Core is infused.
    // Kept with the perks so /aurora reset clears it with them
    public int raw(UUID uuid, String key) {
        return levels.getOrDefault(uuid, Map.of()).getOrDefault(key, 0);
    }

    public void setRaw(UUID uuid, String key, int value) {
        levels.computeIfAbsent(uuid, k -> new HashMap<>()).put(key, value);
        db.async(() -> store.save(uuid, key, value));
    }

    public boolean owns(Player player, Perk perk) {
        return level(player, perk) > 0;
    }

    // Where a perk does not work: true takes it away there
    public void setGiver(BiPredicate<Player, Perk> giver) {
        this.giver = giver;
    }

    // Whether the player has the perk where they stand: bought, and not taken away there
    // (the Gauntlet has no Dash or Double Jump)
    public boolean has(Player player, Perk perk) {
        return owns(player, perk) && !giver.test(player, perk);
    }

    // Null if the next level was bought, otherwise why not
    public String buy(Player player, Perk perk) {
        PlayerData data = players.get(player);
        if (data == null) return "Your profile is still loading";

        int next = level(player, perk) + 1;
        if (next > perk.maxLevel()) return "That perk is already at its highest level";
        if (!data.spendEssence(perk.cost(next))) {
            return "You need " + (perk.cost(next) - data.getEssence()) + " more Essence";
        }
        org.charky.aurora.features.metrics.Metrics.essence(player, -(long) perk.cost(next), "perk");

        UUID uuid = player.getUniqueId();
        levels.computeIfAbsent(uuid, k -> new HashMap<>()).put(perk.id(), next);
        db.async(() -> store.save(uuid, perk.id(), next));

        apply(player);
        scoreboard.updateBoard(player);
        Metrics.event(player, "perk_buy", Metrics.kv("perk", perk.id(), "level", next, "price", perk.cost(next)));
        player.sendMessage(TextUtils.parse("<gold><b>PERK</b> ").append(TextUtils.parse(perk.display()))
                .append(TextUtils.parse(" <yellow>" + next + "<dark_gray>/<gray>" + perk.maxLevel())));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.2f);
        return null;
    }

    // Vitality is real health: mobs hit for a set number of hearts, so twice the
    // hearts takes twice the hits
    private void apply(Player player) {
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(BASE_HEALTH + level(player, Perk.VITALITY));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        apply(event.getPlayer());
    }

    // Next tick, during the event the player is not the respawned one yet
    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            apply(player);
            AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null) player.setHealth(maxHealth.getValue());
        });
    }

    // Every perk goes, and the hearts Vitality gave with them
    public void reset(Player player) {
        UUID uuid = player.getUniqueId();
        levels.remove(uuid);
        db.async(() -> store.deleteAll(uuid));
        apply(player);
    }

    // Trades what it holds for the player with their other loadout, see LoadoutManager
    @Override
    public void swapLoadout(Player player, UUID other) {
        Swaps.keys(levels, player.getUniqueId(), other);
        // Vitality's hearts are the new loadout's
        apply(player);
    }
}
