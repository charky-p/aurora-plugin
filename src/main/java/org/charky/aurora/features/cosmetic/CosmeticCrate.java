package org.charky.aurora.features.cosmetic;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// The Cosmetic Crate (crate.yml, from scripts/data/shops/crate.csv): bought with Essence
// in /customise, it rolls a rarity by its weight and then one of its cosmetics. A
// cosmetic already owned gives back refund percent of the price instead. Crate cosmetics
// are won nowhere else. Read from the file each time, so /refresh changes it
public class CosmeticCrate {
    static final String FILE = "crate.yml";
    public static final List<String> RARITIES = List.of("common", "rare", "epic", "legendary");

    public record Prize(Cosmetic cosmetic, String rarity) {
        public String colour() {
            return switch (rarity) {
                case "legendary" -> "<gold>";
                case "epic" -> "<light_purple>";
                case "rare" -> "<aqua>";
                default -> "<white>";
            };
        }
    }

    // The crate as the file has it now
    public record Pool(int price, int refund, Map<String, Double> weights, List<Prize> prizes) {
        public List<Prize> of(String rarity) {
            return prizes.stream().filter(prize -> prize.rarity().equals(rarity)).toList();
        }

        // A rarity's chance in percent, of the rarities that have any prizes
        public double chance(String rarity) {
            double total = 0;
            for (String each : RARITIES) if (!of(each).isEmpty()) total += weights.getOrDefault(each, 0.0);
            return total <= 0 || of(rarity).isEmpty() ? 0 : weights.getOrDefault(rarity, 0.0) * 100 / total;
        }
    }

    // What one crate gave: the prize, and the Essence back when it was owned already
    public record Result(Prize prize, int refunded) {
    }

    private final JavaPlugin plugin;
    private final CosmeticManager cosmetics;
    private final PlayerManager players;

    public CosmeticCrate(JavaPlugin plugin, CosmeticManager cosmetics, PlayerManager players) {
        this.plugin = plugin;
        this.cosmetics = cosmetics;
        this.players = players;
    }

    public Pool pool() {
        File file = new File(plugin.getDataFolder(), FILE);
        if (!file.exists()) {
            try {
                plugin.saveResource(FILE, false);
            } catch (IllegalArgumentException e) {
                return new Pool(0, 0, Map.of(), List.of());
            }
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        Map<String, Double> weights = new LinkedHashMap<>();
        ConfigurationSection rarities = yaml.getConfigurationSection("rarities");
        for (String rarity : RARITIES) weights.put(rarity, rarities == null ? 0 : rarities.getDouble(rarity));
        List<Prize> prizes = new ArrayList<>();
        for (Map<?, ?> row : yaml.getMapList("items")) {
            Cosmetic cosmetic = Cosmetics.get(String.valueOf(row.get("cosmetic")));
            if (cosmetic != null) prizes.add(new Prize(cosmetic, String.valueOf(row.get("rarity"))));
        }
        return new Pool(yaml.getInt("price", 1500), yaml.getInt("refund", 40), weights, prizes);
    }

    public boolean owns(Player player, Prize prize) {
        return cosmetics.owns(player, prize.cosmetic());
    }

    // Opens one crate. Null result with the reason when it could not be bought
    public Result open(Player player, StringBuilder problem) {
        Pool pool = pool();
        if (pool.prizes().isEmpty()) {
            problem.append("The crate is empty right now");
            return null;
        }
        PlayerData data = players.get(player);
        if (data == null) {
            problem.append("Your profile is still loading");
            return null;
        }
        if (!data.spendEssence(pool.price())) {
            problem.append("You need ").append(pool.price() - data.getEssence()).append(" more Essence");
            return null;
        }
        Prize prize = roll(pool);
        int refunded = 0;
        if (owns(player, prize)) {
            refunded = pool.price() * pool.refund() / 100;
            data.addEssence(refunded);
        } else {
            cosmetics.give(player.getUniqueId(), prize.cosmetic().id());
        }
        if (prize.rarity().equals("legendary")) {
            Bukkit.getServer().broadcast(TextUtils.parse("<gold>✦ <white>" + player.getName()
                    + " <gray>won a <gold>legendary</gold> from the Cosmetic Crate: ").append(prize.cosmetic().component()));
        }
        return new Result(prize, refunded);
    }

    private static Prize roll(Pool pool) {
        double total = 0;
        for (String rarity : RARITIES) if (!pool.of(rarity).isEmpty()) total += Math.max(0, pool.weights().getOrDefault(rarity, 0.0));
        String picked = null;
        if (total > 0) {
            double roll = ThreadLocalRandom.current().nextDouble(total);
            for (String rarity : RARITIES) {
                if (pool.of(rarity).isEmpty()) continue;
                roll -= Math.max(0, pool.weights().getOrDefault(rarity, 0.0));
                if (roll < 0) {
                    picked = rarity;
                    break;
                }
            }
        }
        List<Prize> choices = picked == null ? pool.prizes() : pool.of(picked);
        return choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
    }
}
