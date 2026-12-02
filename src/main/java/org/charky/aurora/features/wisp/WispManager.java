package org.charky.aurora.features.wisp;

import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.database.PetStore;
import org.charky.aurora.core.models.PetModel;
import org.charky.aurora.core.models.PetRarityModel;
import org.charky.aurora.core.models.WispModel;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// The Aurora Wisp: every player's companion, carrying pets that make them better at
// mining. Each pet comes from a zone (wisp_pets.csv) and gives Fortune, XP Boost and
// Coin Boost, more for later zones. Each level adds a hundredth, so a level 100 pet gives
// about twice what it did at level 1 and a pet from a mine or two later already beats it.
// It sells for more the higher it is (sellPrice). Carried pets level up
// from the XP of what their player mines. Pets drop now and then from their zone's
// blocks, are bought and sold for Coins, and a player may own several of one kind.
// The wisp is upgraded with Coins: more slots, and faster pet XP (wisp.csv).
// Everything is loaded at start and changed on the main thread, saved as it changes
public class WispManager {
    static final int MAX_LEVEL = 100;
    static final double PER_LEVEL = 0.01;
    // A level adds this share of the base sell price: a level 100 pet sells for about 6 times
    static final double SELL_PER_LEVEL = 0.05;
    public static final String SLOTS = "slots";
    public static final String SPEED = "speed";
    // Feeding a pet: pet XP a Coin buys. A level costs 50 x level^2 / 10 Coins: 125 at
    // level 5, 500 at 10, 4,500 at 30, 49,000 at 99, so level 100 is a long Coin goal
    public static final long XP_PER_COIN = 10;

    private final DataRegistry registry;
    private final PetStore store;
    private final PlayerManager players;
    private final Map<UUID, List<OwnedPet>> pets;
    // uuid -> {slots level, speed level}, both from 1
    private final Map<UUID, int[]> wisps;
    // Extra pet XP as a fraction (Pet Trainer, a prestige upgrade), 0 until it is set
    private java.util.function.ToDoubleFunction<UUID> petXpBonus = uuid -> 0;

    private java.util.function.ToIntFunction<UUID> extraSlots = uuid -> 0;

    public void setExtraSlots(java.util.function.ToIntFunction<UUID> extraSlots) {
        this.extraSlots = extraSlots;
    }

    public void setPetXpBonus(java.util.function.ToDoubleFunction<UUID> petXpBonus) {
        this.petXpBonus = petXpBonus;
    }

    // Bumped whenever what a player carries changes, so the wisp redraws its pets
    private final Map<UUID, Integer> versions = new HashMap<>();

    public WispManager(DataRegistry registry, PetStore store, PlayerManager players) {
        this.registry = registry;
        this.store = store;
        this.players = players;
        this.pets = store.loadPets();
        this.wisps = store.loadWisps();
    }

    // XP a pet needs from one level to the next
    public static long xpForNext(int level) {
        return 50L * level * level;
    }

    // What a pet sells for at a level: its base price, more with every level
    public static double sellPrice(PetModel pet, int level) {
        return pet.sell * (1 + SELL_PER_LEVEL * (Math.max(1, level) - 1));
    }

    // What a rarity multiplies a pet's stats and price by, 1 for one not in pet_rarities.csv
    public double multiplier(String rarity) {
        PetRarityModel model = registry.getPetRarity(rarity);
        return model == null ? 1.0 : model.multiplier;
    }

    // "<gold>Legendary", the rarity in its colour
    public String rarityName(String rarity) {
        PetRarityModel model = registry.getPetRarity(rarity);
        return model == null ? "" : model.colour + model.name;
    }

    // What one owned pet sells for, its rarity included
    public double sellPrice(OwnedPet owned) {
        PetModel pet = registry.getPet(owned.pet());
        return pet == null ? 0 : sellPrice(pet, owned.level()) * multiplier(owned.rarity());
    }

    // The rarity every bought pet is, the first in pet_rarities.csv
    private String firstRarity() {
        return registry.getPetRarities().isEmpty() ? "common" : registry.getPetRarities().keySet().iterator().next();
    }

    // A rarity by the weights of pet_rarities.csv, for a pet found while mining
    private String rollRarity() {
        double total = registry.getPetRarities().values().stream().mapToDouble(r -> Math.max(0, r.weight)).sum();
        if (total <= 0) return firstRarity();
        double roll = ThreadLocalRandom.current().nextDouble(total);
        for (Map.Entry<String, PetRarityModel> entry : registry.getPetRarities().entrySet()) {
            roll -= Math.max(0, entry.getValue().weight);
            if (roll < 0) return entry.getKey();
        }
        return firstRarity();
    }

    // What a pet of this kind gives of a stat at a level: its base, a hundredth more a level
    public static double statAt(PetModel pet, String stat, int level) {
        double base = switch (stat) {
            case "fortune" -> pet.fortune;
            case "xp_boost" -> pet.xp_boost;
            case "coin_boost" -> pet.coin_boost;
            case "essence_boost" -> pet.essence_boost;
            default -> 0;
        };
        return base * (1 + PER_LEVEL * (Math.max(1, level) - 1));
    }

    public List<OwnedPet> owned(UUID uuid) {
        return List.copyOf(pets.getOrDefault(uuid, List.of()));
    }

    // The pets the wisp carries, in slot order
    public List<OwnedPet> carried(UUID uuid) {
        return pets.getOrDefault(uuid, List.of()).stream().filter(OwnedPet::carried)
                .sorted(Comparator.comparingInt(OwnedPet::slot)).toList();
    }

    public int version(UUID uuid) {
        return versions.getOrDefault(uuid, 0);
    }

    // What every carried pet adds to a stat together (fortune, xp_boost, coin_boost),
    // each times its rarity
    public double bonus(UUID uuid, String stat) {
        double total = 0;
        for (OwnedPet pet : carried(uuid)) total += statOf(pet, stat);
        return total;
    }

    // What one owned pet gives of a stat: its kind at its level, times its rarity
    public double statOf(OwnedPet pet, String stat) {
        PetModel model = registry.getPet(pet.pet());
        return model == null ? 0 : statAt(model, stat, pet.level()) * multiplier(pet.rarity());
    }

    // Coins to feed a pet to its next level, 0 at the top
    public static double feedCost(OwnedPet pet) {
        if (pet.level() >= MAX_LEVEL) return 0;
        long missing = Math.max(0, xpForNext(pet.level()) - pet.xp());
        return Math.ceil((double) missing / XP_PER_COIN);
    }

    // Spends Coins to take a pet up one level. Null when done, otherwise why not
    public String feed(Player player, OwnedPet pet) {
        if (pet.level() >= MAX_LEVEL) return "That pet is at the top level";
        if (!pets.getOrDefault(player.getUniqueId(), List.of()).contains(pet)) return "You don't have that pet";
        if (!spend(player, feedCost(pet))) return "Not enough Coins";
        pet.setProgress(pet.level() + 1, 0);
        store.save(pet);
        if (pet.carried()) changed(player.getUniqueId());
        Sounds.LEVEL_UP.play(player);
        return null;
    }

    // Every pet goes back to level 1, kept with its rarity: what a prestige does to pets
    public void resetLevels(Player player) {
        for (OwnedPet pet : pets.getOrDefault(player.getUniqueId(), List.of())) {
            pet.setProgress(1, 0);
            store.save(pet);
        }
        changed(player.getUniqueId());
    }

    // The level of an upgrade (1 for none bought) and what it is worth
    public int upgradeLevel(UUID uuid, String kind) {
        int[] wisp = wisps.getOrDefault(uuid, new int[]{1, 1});
        return Math.max(1, kind.equals(SLOTS) ? wisp[0] : wisp[1]);
    }

    // Slots include the ones prestige milestones give
    public int upgradeValue(UUID uuid, String kind) {
        List<WispModel> levels = registry.getWispLevels(kind);
        int extra = kind.equals(SLOTS) ? extraSlots.applyAsInt(uuid) : 0;
        if (levels.isEmpty()) return kind.equals(SLOTS) ? 1 + extra : 100;
        return levels.get(Math.min(upgradeLevel(uuid, kind), levels.size()) - 1).value + extra;
    }

    // The next level of an upgrade, null when it is maxed
    public WispModel nextUpgrade(UUID uuid, String kind) {
        List<WispModel> levels = registry.getWispLevels(kind);
        int level = upgradeLevel(uuid, kind);
        return level < levels.size() ? levels.get(level) : null;
    }

    // Null when bought, otherwise why not
    public String upgrade(Player player, String kind) {
        UUID uuid = player.getUniqueId();
        WispModel next = nextUpgrade(uuid, kind);
        if (next == null) return "That is already maxed";
        if (!spend(player, next.cost)) return "Not enough Coins";
        int[] wisp = wisps.computeIfAbsent(uuid, k -> new int[]{1, 1});
        if (kind.equals(SLOTS)) wisp[0] = upgradeLevel(uuid, SLOTS) + 1;
        else wisp[1] = upgradeLevel(uuid, SPEED) + 1;
        store.saveWisp(uuid, wisp[0], wisp[1]);
        Sounds.RARE.play(player);
        return null;
    }

    // Null when bought, otherwise why not
    public String buy(Player player, String petId) {
        PetModel pet = registry.getPet(petId);
        if (pet == null) return "There is no such pet";
        if (!spend(player, pet.price)) return "Not enough Coins";
        if (give(player, petId, firstRarity()) == null) return "Could not save the pet, try again";
        Sounds.BUY.play(player);
        return null;
    }

    // Null when sold, otherwise why not. A carried pet is taken off the wisp first
    public String sell(Player player, OwnedPet owned) {
        PetModel pet = registry.getPet(owned.pet());
        List<OwnedPet> list = pets.get(player.getUniqueId());
        if (pet == null || list == null || !list.remove(owned)) return "You don't have that pet";
        store.remove(owned.id());
        players.addCoins(player, sellPrice(pet, owned.level()) * multiplier(owned.rarity()));
        if (owned.carried()) changed(player.getUniqueId());
        Sounds.BUY.play(player);
        return null;
    }

    // Puts a pet on the wisp's first free slot, or takes it off. Null when done
    public String toggle(Player player, OwnedPet owned) {
        UUID uuid = player.getUniqueId();
        if (owned.carried()) {
            owned.setSlot(-1);
        } else {
            List<Integer> taken = carried(uuid).stream().map(OwnedPet::slot).toList();
            int free = -1;
            for (int slot = 0; slot < upgradeValue(uuid, SLOTS); slot++) {
                if (!taken.contains(slot)) {
                    free = slot;
                    break;
                }
            }
            if (free < 0) return "Your wisp is full, take a pet off or buy another slot";
            owned.setSlot(free);
        }
        store.save(owned);
        changed(uuid);
        Sounds.CLICK.play(player);
        return null;
    }

    // After a block is mined: its XP feeds every carried pet (faster with the speed
    // upgrade), and its zone's pet may drop, likelier with Luck
    public void mined(Player player, String blockId, long xp, int luck) {
        UUID uuid = player.getUniqueId();
        long petXp = Math.round(xp * upgradeValue(uuid, SPEED) / 100.0 * (1 + petXpBonus.applyAsDouble(uuid)));
        for (OwnedPet pet : carried(uuid)) {
            if (pet.level() >= MAX_LEVEL) continue;
            int level = pet.level();
            long into = pet.xp() + petXp;
            while (level < MAX_LEVEL && into >= xpForNext(level)) {
                into -= xpForNext(level);
                level++;
            }
            boolean up = level > pet.level();
            pet.setProgress(level, level >= MAX_LEVEL ? 0 : into);
            store.save(pet);
            if (up) {
                PetModel model = registry.getPet(pet.pet());
                TextUtils.send(player, "<accent><b>PET LEVEL UP!</b> <white>" + (model == null ? pet.pet() : model.name)
                        + " <gray>is now level <white>" + level);
                Sounds.LEVEL_UP.play(player);
            }
        }

        for (String zone : registry.getZoneSources().zonesOfBlock(blockId)) {
            for (Map.Entry<String, PetModel> entry : registry.getPets().entrySet()) {
                PetModel pet = entry.getValue();
                if (!pet.zone.equalsIgnoreCase(zone)) continue;
                double chance = pet.drop_chance / 100 * (1 + Math.max(0, luck) * 0.05);
                if (ThreadLocalRandom.current().nextDouble() >= chance) continue;
                String rarity = rollRarity();
                if (give(player, entry.getKey(), rarity) == null) continue;
                String found = rarityName(rarity) + " <white>" + pet.name;
                player.showTitle(Title.title(TextUtils.parse("<gradient:#7F7FD5:#91EAE4><b>PET FOUND!"),
                        TextUtils.parse(found)));
                Sounds.RARE.play(player);
                for (Player online : Bukkit.getOnlinePlayers()) {
                    TextUtils.send(online, "<accent><b>" + player.getName() + "</b> <gray>found a " + found + "<gray>!");
                }
            }
        }
    }

    // A new pet in the player's collection, carried at once when the wisp has room
    private OwnedPet give(Player player, String petId, String rarity) {
        UUID uuid = player.getUniqueId();
        int id = store.add(uuid, petId, rarity);
        if (id < 0) return null;
        OwnedPet pet = new OwnedPet(id, petId, rarity, 1, 0, -1);
        pets.computeIfAbsent(uuid, k -> new ArrayList<>()).add(pet);
        if (carried(uuid).size() < upgradeValue(uuid, SLOTS)) toggle(player, pet);
        return pet;
    }

    // Every pet and wisp upgrade the player has goes, for a full reset
    public void reset(Player player) {
        UUID uuid = player.getUniqueId();
        for (OwnedPet pet : pets.getOrDefault(uuid, List.of())) store.remove(pet.id());
        pets.remove(uuid);
        wisps.remove(uuid);
        store.saveWisp(uuid, 1, 1);
        changed(uuid);
    }

    private boolean spend(Player player, double coins) {
        PlayerData data = players.get(player);
        return data != null && data.spendCoins(coins);
    }

    private void changed(UUID uuid) {
        versions.merge(uuid, 1, Integer::sum);
    }
}
