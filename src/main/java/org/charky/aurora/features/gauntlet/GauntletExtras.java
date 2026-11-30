package org.charky.aurora.features.gauntlet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// The parts of gauntlet.yml for the merchant, weapon abilities, pets, relics and run
// charms (merchant.csv, abilities.csv, ability_ranks.csv, pets.csv, relics.csv, charms.csv)
public record GauntletExtras(Map<String, Ware> merchant, Map<String, Ability> abilities, List<AbilityRank> abilityRanks,
                             Map<String, Pet> pets, Map<String, Relic> relics, Map<String, Charm> charms,
                             Map<String, DuelMode> duelModes, List<PackageLoot> pvpPackage, List<PackageTier> pvpPackageTiers,
                             List<StreakReward> pvpStreaks) {
    public static final GauntletExtras EMPTY = new GauntletExtras(Map.of(), Map.of(), List.of(), Map.of(), Map.of(), Map.of(), Map.of(),
            List.of(), List.of(), List.of());

    // What a kill streak of this length in the PvP zone hands out: item:<ITEM>:<amount>
    // or effect:<EFFECT>:<level>:<seconds>
    public record StreakReward(int streak, String reward, String description) {
        public String part(int index) {
            String[] parts = reward.split(":");
            return parts.length > index ? parts[index] : "";
        }
    }

    // One thing a PvP zone care package of a tier can hold: chance percent of min to max
    // of it. The item is care loot, or gear:<id> for gauntlet gear
    public record PackageLoot(String tier, String item, int min, int max, double chance) {
    }

    // How good a PvP zone care package is, how often one of it lands against the others,
    // and the colour (#RRGGBB) of the particles around its chest
    public record PackageTier(String id, String name, double weight, String colour) {
    }

    // A kind of duel (duel_modes.csv): weapons is all, bow or sword (only that weapon and
    // the armour), items are handed out on top (item as care loot names it), build lets
    // blocks be placed and broken in the arena, ranked changes the rating
    public record DuelMode(String id, String name, String icon, String description, String weapons,
                           List<Map.Entry<String, Integer>> items, boolean build, boolean ranked) {
    }

    // A one-run buff bought with Cores before a run (charms.csv): kind is rare_boon,
    // epic_boon, shards (amount percent more) or revive (amount more Second Winds)
    public record Charm(String id, String name, String icon, String description, String kind, double amount, int cores) {
    }

    // A merchant offer. kind is heal, reroll, boon:<rarity> or item:<MATERIAL>:<amount>;
    // price is a percent of the Shards a run has made by the floor it is offered on
    public record Ware(String id, String name, String icon, String description, String kind, double price, double weight) {
        public String type() {
            return kind.split(":")[0];
        }

        // The part after the type: a boon's rarity, an item's material
        public String arg(int index) {
            String[] parts = kind.split(":");
            return parts.length > index + 1 ? parts[index + 1] : "";
        }
    }

    // A weapon's sneak + right click ability: damage is a percent of the weapon's hit
    public record Ability(String gear, String kind, String name, String description, double damage, double cooldown,
                          double radius) {
    }

    // What a rank of an ability costs, the first one free with the weapon
    public record AbilityRank(int rank, int shards, int cores) {
    }

    // A pet: its bonus to stat is base at level 1 and per_level more a level after.
    // Sold for shards when that is above 0, dropped by boss at chance percent a kill
    public record Pet(String id, String name, String entity, String description, String stat, double base, double perLevel,
                      int shards, String boss, double chance) {
        public double bonus(int level) {
            return base + perLevel * Math.max(0, level - 1);
        }
    }

    // A boss's relic: equipped, it adds amount to stat in runs
    public record Relic(String id, String name, String boss, String icon, String description, String stat, double amount) {
    }

    public int maxAbilityRank() {
        return abilityRanks.stream().mapToInt(AbilityRank::rank).max().orElse(1);
    }

    public AbilityRank abilityRank(int rank) {
        return abilityRanks.stream().filter(r -> r.rank() == rank).findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    static GauntletExtras parse(Map<String, Object> root) {
        Map<String, Ware> merchant = new LinkedHashMap<>();
        section(root, "merchant").forEach((id, row) -> merchant.put(id, new Ware(id, str(row.get("name")), str(row.get("icon")),
                str(row.get("description")), str(row.get("kind")), num(row.get("price")), num(row.get("weight")))));
        Map<String, Ability> abilities = new LinkedHashMap<>();
        section(root, "abilities").forEach((gear, row) -> abilities.put(gear, new Ability(gear, str(row.get("kind")),
                str(row.get("name")), str(row.get("description")), num(row.get("damage")), num(row.get("cooldown")),
                num(row.get("radius")))));
        List<AbilityRank> ranks = new ArrayList<>();
        if (root.get("ability_ranks") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> row) {
                    ranks.add(new AbilityRank((int) num(row.get("rank")), (int) num(row.get("shards")), (int) num(row.get("cores"))));
                }
            }
        }
        Map<String, Pet> pets = new LinkedHashMap<>();
        section(root, "pets").forEach((id, row) -> pets.put(id, new Pet(id, str(row.get("name")), str(row.get("entity")),
                str(row.get("description")), str(row.get("stat")), num(row.get("base")), num(row.get("per_level")),
                (int) num(row.get("shards")), str(row.get("boss")), num(row.get("chance")))));
        Map<String, Relic> relics = new LinkedHashMap<>();
        section(root, "relics").forEach((id, row) -> relics.put(id, new Relic(id, str(row.get("name")), str(row.get("boss")),
                str(row.get("icon")), str(row.get("description")), str(row.get("stat")), num(row.get("amount")))));
        Map<String, Charm> charms = new LinkedHashMap<>();
        section(root, "charms").forEach((id, row) -> charms.put(id, new Charm(id, str(row.get("name")), str(row.get("icon")),
                str(row.get("description")), str(row.get("kind")), num(row.get("amount")), (int) num(row.get("cores")))));
        Map<String, DuelMode> duelModes = new LinkedHashMap<>();
        section(root, "duel_modes").forEach((id, row) -> {
            List<Map.Entry<String, Integer>> items = new ArrayList<>();
            if (row.get("items") instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> entry) items.add(Map.entry(str(entry.get("item")), (int) num(entry.get("amount"))));
                }
            }
            duelModes.put(id, new DuelMode(id, str(row.get("name")), str(row.get("icon")), str(row.get("description")),
                    str(row.get("weapons")), List.copyOf(items), Boolean.TRUE.equals(row.get("build")), Boolean.TRUE.equals(row.get("ranked"))));
        });
        List<PackageLoot> pvpPackage = new ArrayList<>();
        if (root.get("pvp_package") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> row) {
                    pvpPackage.add(new PackageLoot(str(row.get("tier")), str(row.get("item")), (int) num(row.get("min")),
                            (int) num(row.get("max")), num(row.get("chance"))));
                }
            }
        }
        List<PackageTier> pvpPackageTiers = new ArrayList<>();
        if (root.get("pvp_package_tiers") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> row) {
                    pvpPackageTiers.add(new PackageTier(str(row.get("tier")), str(row.get("name")), num(row.get("weight")),
                            str(row.get("colour"))));
                }
            }
        }
        List<StreakReward> pvpStreaks = new ArrayList<>();
        if (root.get("pvp_streaks") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> row) {
                    pvpStreaks.add(new StreakReward((int) num(row.get("streak")), str(row.get("reward")), str(row.get("description"))));
                }
            }
        }
        return new GauntletExtras(merchant, abilities, List.copyOf(ranks), pets, relics, charms, duelModes, List.copyOf(pvpPackage),
                List.copyOf(pvpPackageTiers), List.copyOf(pvpStreaks));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> section(Map<String, Object> root, String key) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        if (root.get(key) instanceof Map<?, ?> map) {
            map.forEach((id, row) -> {
                if (row instanceof Map<?, ?> fields) out.put(String.valueOf(id), (Map<String, Object>) fields);
            });
        }
        return out;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static double num(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0;
    }
}
