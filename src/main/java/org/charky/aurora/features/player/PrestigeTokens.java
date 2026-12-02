package org.charky.aurora.features.player;

import org.bukkit.entity.Player;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.database.PrestigeStore;
import org.charky.aurora.core.models.PrestigeUpgradeModel;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// Prestige tokens: a prestige pays them by the level reached (Prestige.tokensAt), and
// they buy prestige upgrades that are kept for good (prestige_upgrades.csv): start a run
// at a higher level (Start Level), with pick levels (Head Start), more XP and Coins
// (Prospector), faster pet XP (Pet Trainer). Loaded at start, saved as it changes
public class PrestigeTokens {
    public static final String PICK_LEVELS = "pick_levels";
    public static final String XP_COINS = "xp_coins";
    public static final String PET_XP = "pet_xp";
    public static final String START_LEVELS = "start_levels";

    private final DataRegistry registry;
    private final PrestigeStore store;
    private final Map<UUID, Integer> tokens = new HashMap<>();
    private final Map<UUID, Map<String, Integer>> upgrades = new HashMap<>();
    // How many times a player has prestiged, for the milestones
    private java.util.function.ToIntFunction<UUID> prestigeOf = uuid -> 0;

    public PrestigeTokens(DataRegistry registry, PrestigeStore store) {
        this.registry = registry;
        this.store = store;
        store.loadAll().forEach((uuid, saved) -> {
            tokens.put(uuid, saved.tokens());
            upgrades.put(uuid, new LinkedHashMap<>(saved.upgrades()));
        });
    }

    public void setPrestigeOf(java.util.function.ToIntFunction<UUID> prestigeOf) {
        this.prestigeOf = prestigeOf;
    }

    public int tokens(UUID uuid) {
        return tokens.getOrDefault(uuid, 0);
    }

    public int level(UUID uuid, String upgrade) {
        return upgrades.getOrDefault(uuid, Map.of()).getOrDefault(upgrade, 0);
    }

    public void add(UUID uuid, int amount) {
        if (amount <= 0) return;
        tokens.merge(uuid, amount, Integer::sum);
        save(uuid);
    }

    // Null when bought, otherwise why not
    public String buy(Player player, String id) {
        UUID uuid = player.getUniqueId();
        PrestigeUpgradeModel upgrade = registry.getPrestigeUpgrades().get(id);
        if (upgrade == null) return "There is no such upgrade";
        int level = level(uuid, id);
        if (level >= upgrade.max) return "That is maxed";
        int cost = upgrade.cost(level);
        if (tokens(uuid) < cost) return "Not enough prestige tokens";
        tokens.put(uuid, tokens(uuid) - cost);
        upgrades.computeIfAbsent(uuid, k -> new LinkedHashMap<>()).put(id, level + 1);
        save(uuid);
        Sounds.BUY.play(player);
        return null;
    }

    // What every upgrade with this effect adds together: pick levels, or a fraction
    // (0.3 for 30%) for the percent ones
    public double effect(UUID uuid, String effect) {
        double total = 0;
        for (Map.Entry<String, PrestigeUpgradeModel> entry : registry.getPrestigeUpgrades().entrySet()) {
            if (!effect.equals(entry.getValue().effect)) continue;
            total += level(uuid, entry.getKey()) * entry.getValue().per_level;
        }
        return effect.equals(PICK_LEVELS) || effect.equals(START_LEVELS) ? total : total / 100.0;
    }

    // What XP and Coins are multiplied by: Prospector and the milestones, 1 with neither
    public double multiplier(UUID uuid) {
        return 1 + effect(uuid, XP_COINS) + Milestones.xpCoins(prestigeOf.applyAsInt(uuid));
    }

    // What Fortune is multiplied by from the milestones, 1 before the first prestige
    public double fortuneMultiplier(UUID uuid) {
        return 1 + Milestones.fortune(prestigeOf.applyAsInt(uuid));
    }

    // More wisp slots from the milestones
    public int extraSlots(UUID uuid) {
        return Milestones.slots(prestigeOf.applyAsInt(uuid));
    }

    // Everything goes, for a full reset
    public void reset(UUID uuid) {
        tokens.remove(uuid);
        upgrades.remove(uuid);
        store.delete(uuid);
    }

    private void save(UUID uuid) {
        store.save(uuid, tokens(uuid), upgrades.getOrDefault(uuid, Map.of()));
    }
}
