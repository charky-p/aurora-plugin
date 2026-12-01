package org.charky.aurora.features.cosmetic;

import org.charky.aurora.features.metrics.Metrics;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.models.BoosterModel;
import org.charky.aurora.features.booster.Boosters;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// The Cosmetic Crates (crate.yml, from scripts/data/shops/crates.csv and crate.csv): each
// bought with its currency, Essence or the Gauntlet's Shards (a Wallet the Gauntlet
// registers), it rolls a rarity by its weight and then one of its cosmetics. A cosmetic
// already owned gives back refund percent of the price instead. Crate cosmetics are won
// nowhere else. Read from the file each time, so /refresh changes it
public class CosmeticCrate {
    static final String FILE = "crate.yml";
    public static final String ESSENCE = "essence";
    public static final List<String> RARITIES = List.of("common", "rare", "epic", "legendary");

    // How a crate is paid for
    public interface Wallet {
        int balance(Player player);

        // False when the player can't pay
        boolean spend(Player player, int amount);

        void give(Player player, int amount);

        // "Essence", "Shards", with its colour
        String name();
    }

    // A cosmetic, or a booster (boosters.csv, then cosmetic is null): never owned, so
    // always given and never refunded
    public record Prize(Cosmetic cosmetic, String boosterId, BoosterModel booster, String rarity) {
        public String colour() {
            return colourOf(rarity);
        }

        public boolean isBooster() {
            return booster != null;
        }

        public Material icon() {
            if (!isBooster()) return cosmetic.icon();
            Material icon = Material.matchMaterial(booster.icon);
            return icon == null || !icon.isItem() ? Material.EXPERIENCE_BOTTLE : icon;
        }

        public Component component() {
            return isBooster() ? TextUtils.parse("<#FFE14D>" + booster.name) : cosmetic.component();
        }

        // What kind of prize, under its name
        public String kind() {
            return isBooster() ? Boosters.effect(booster) + " for " + booster.minutes + " min" : cosmetic.type().title();
        }
    }

    public record Crate(String id, String name, Material icon, String currency, int price, int refund, String description,
                        Map<String, Double> weights, List<Prize> prizes) {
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

    // What one crate gave: the prize, and what came back when it was owned already
    public record Result(Prize prize, int refunded) {
    }

    private final JavaPlugin plugin;
    private final CosmeticManager cosmetics;
    private final Map<String, Wallet> wallets = new HashMap<>();
    // Gives the booster prizes, null until set (then crates have only cosmetics)
    private Boosters boosters;

    public CosmeticCrate(JavaPlugin plugin, CosmeticManager cosmetics, PlayerManager players) {
        this.plugin = plugin;
        this.cosmetics = cosmetics;
        wallets.put(ESSENCE, new Wallet() {
            @Override
            public int balance(Player player) {
                PlayerData data = players.get(player);
                return data == null ? 0 : data.getEssence();
            }

            @Override
            public boolean spend(Player player, int amount) {
                PlayerData data = players.get(player);
                boolean paid = data != null && data.spendEssence(amount);
                if (paid) org.charky.aurora.features.metrics.Metrics.essence(player, -amount, "crate");
                return paid;
            }

            @Override
            public void give(Player player, int amount) {
                PlayerData data = players.get(player);
                if (data == null) return;
                data.addEssence(amount);
                org.charky.aurora.features.metrics.Metrics.essence(player, amount, "crate");
            }

            @Override
            public String name() {
                return "<light_purple>Essence";
            }
        });
    }

    public void setBoosters(Boosters boosters) {
        this.boosters = boosters;
    }

    // Another currency a crate can cost, the Gauntlet's Shards
    public void registerWallet(String currency, Wallet wallet) {
        wallets.put(currency, wallet);
    }

    public Wallet wallet(String currency) {
        return wallets.get(currency);
    }

    static String colourOf(String rarity) {
        return switch (rarity) {
            case "legendary" -> "<gold>";
            case "epic" -> "<light_purple>";
            case "rare" -> "<aqua>";
            default -> "<white>";
        };
    }

    // Every crate in the file's order, with the currencies the server has a wallet for
    public List<Crate> crates() {
        File file = new File(plugin.getDataFolder(), FILE);
        if (!file.exists()) {
            try {
                plugin.saveResource(FILE, false);
            } catch (IllegalArgumentException e) {
                return List.of();
            }
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        Map<String, List<Prize>> prizes = new HashMap<>();
        for (Map<?, ?> row : yaml.getMapList("items")) {
            Prize prize;
            if (row.get("booster") != null) {
                String id = String.valueOf(row.get("booster"));
                BoosterModel booster = boosters == null ? null : boosters.model(id);
                if (booster == null) continue;
                prize = new Prize(null, id, booster, String.valueOf(row.get("rarity")));
            } else {
                Cosmetic cosmetic = Cosmetics.get(String.valueOf(row.get("cosmetic")));
                if (cosmetic == null) continue;
                prize = new Prize(cosmetic, null, null, String.valueOf(row.get("rarity")));
            }
            prizes.computeIfAbsent(String.valueOf(row.get("crate")), k -> new ArrayList<>()).add(prize);
        }
        List<Crate> crates = new ArrayList<>();
        ConfigurationSection section = yaml.getConfigurationSection("crates");
        if (section == null) return crates;
        for (String id : section.getKeys(false)) {
            ConfigurationSection crate = section.getConfigurationSection(id);
            if (crate == null || !wallets.containsKey(crate.getString("currency", ESSENCE))) continue;
            Map<String, Double> weights = new LinkedHashMap<>();
            for (String rarity : RARITIES) weights.put(rarity, crate.getDouble("weights." + rarity));
            Material icon = Material.matchMaterial(crate.getString("icon", "ENDER_CHEST"));
            crates.add(new Crate(id, crate.getString("name", id), icon == null || !icon.isItem() ? Material.ENDER_CHEST : icon,
                    crate.getString("currency", ESSENCE), crate.getInt("price"), crate.getInt("refund"),
                    crate.getString("description", ""), weights, List.copyOf(prizes.getOrDefault(id, List.of()))));
        }
        return crates;
    }

    public Crate crate(String id) {
        return crates().stream().filter(crate -> crate.id().equals(id)).findFirst().orElse(null);
    }

    public boolean owns(Player player, Prize prize) {
        return !prize.isBooster() && cosmetics.owns(player, prize.cosmetic());
    }

    // How many cosmetics a crate has, its boosters left out
    public static int cosmeticCount(Crate crate) {
        return (int) crate.prizes().stream().filter(prize -> !prize.isBooster()).count();
    }

    // How many of a crate's cosmetics the player has
    public int owned(Player player, Crate crate) {
        return (int) crate.prizes().stream().filter(prize -> owns(player, prize)).count();
    }

    // Opens one crate. Null result with the reason when it could not be bought
    public Result open(Player player, String crateId, StringBuilder problem) {
        Crate crate = crate(crateId);
        if (crate == null || crate.prizes().isEmpty()) {
            problem.append("That crate is empty right now");
            return null;
        }
        Wallet wallet = wallets.get(crate.currency());
        if (!wallet.spend(player, crate.price())) {
            problem.append("You need ").append(crate.price() - wallet.balance(player)).append(" more ")
                    .append(PlainTextComponentSerializer.plainText().serialize(TextUtils.parse(wallet.name())));
            return null;
        }
        Prize prize = roll(crate);
        int refunded = 0;
        if (owns(player, prize)) {
            refunded = crate.price() * crate.refund() / 100;
            wallet.give(player, refunded);
        } else if (prize.isBooster()) {
            boosters.give(player, prize.boosterId(), 1);
        } else {
            cosmetics.give(player.getUniqueId(), prize.cosmetic().id());
        }
        String won = prize.isBooster() ? prize.boosterId() : prize.cosmetic().id();
        Metrics.event(player, "crate_open", Metrics.kv("crate", crate.id(), "cosmetic", won, "rarity", prize.rarity(),
                "price", crate.price(), "currency", crate.currency(), "refunded", refunded));
        if (prize.rarity().equals("legendary")) {
            Bukkit.getServer().broadcast(TextUtils.parse("<gold>✦ <white>" + player.getName() + " <gray>won a <gold>legendary</gold> from the "
                    + crate.name() + "<reset><gray>: ").append(prize.component()));
        }
        return new Result(prize, refunded);
    }

    private static Prize roll(Crate crate) {
        double total = 0;
        for (String rarity : RARITIES) if (!crate.of(rarity).isEmpty()) total += Math.max(0, crate.weights().getOrDefault(rarity, 0.0));
        String picked = null;
        if (total > 0) {
            double roll = ThreadLocalRandom.current().nextDouble(total);
            for (String rarity : RARITIES) {
                if (crate.of(rarity).isEmpty()) continue;
                roll -= Math.max(0, crate.weights().getOrDefault(rarity, 0.0));
                if (roll < 0) {
                    picked = rarity;
                    break;
                }
            }
        }
        List<Prize> choices = picked == null ? crate.prizes() : crate.of(picked);
        return choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
    }
}
