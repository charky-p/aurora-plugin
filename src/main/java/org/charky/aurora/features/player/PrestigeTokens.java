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

// Prestige tokens: a prestige pays them for every zone the run maxed, and they buy
// prestige upgrades that are kept for good (prestige_upgrades.csv): start a run with
// pick levels (Head Start), more XP and Coins (Prospector), faster pet XP (Pet
// Trainer). So prestiging early is worth a little and pushing further worth more, and
// every run catches up faster than the last. Loaded at start, saved as it changes
public class PrestigeTokens {
    public static final String PICK_LEVELS = "pick_levels";
    public static final String XP_COINS = "xp_coins";
    public static final String PET_XP = "pet_xp";

    private final DataRegistry registry;
    private final PrestigeStore store;
    private final Map<UUID, Integer> tokens = new HashMap<>();
    private final Map<UUID, Map<String, Integer>> upgrades = new HashMap<>();

    public PrestigeTokens(DataRegistry registry, PrestigeStore store) {
        this.registry = registry;
        this.store = store;
        store.loadAll().forEach((uuid, saved) -> {
            tokens.put(uuid, saved.tokens());
            upgrades.put(uuid, new LinkedHashMap<>(saved.upgrades()));
        });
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
        return effect.equals(PICK_LEVELS) ? total : total / 100.0;
    }

    // What XP and Coins are multiplied by, 1 with no Prospector
    public double multiplier(UUID uuid) {
        return 1 + effect(uuid, XP_COINS);
    }

    // Tokens a prestige pays for the zones a run maxed: zone n of the main line pays
    // 0.3 x n^1.5, so 6 for Origin, 89 up to the Marsh, 420 for the whole Overworld
    public static int tokensFor(int zoneNumber) {
        return (int) Math.floor(0.3 * Math.pow(zoneNumber, 1.5));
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
