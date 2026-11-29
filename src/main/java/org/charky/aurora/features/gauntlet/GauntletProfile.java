package org.charky.aurora.features.gauntlet;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// What a player keeps from the gauntlet between runs: Shards and Cores to spend in
// the forge, the level of each piece of gear unlocked (missing means locked), the
// best floor cleared, runs played, the care package level, milestones paid, the
// starting kit and where it all sits in the inventory, and the last runs
public class GauntletProfile {
    public int shards;
    public int cores;
    public int best;
    public int runs;
    public int care = 1;
    public final Map<String, Integer> gear = new LinkedHashMap<>();
    public final Set<Integer> milestones = new HashSet<>();
    // Starting kit items bought and their level
    public final Map<String, Integer> setup = new LinkedHashMap<>();
    // Talents bought and their level
    public final Map<String, Integer> talents = new LinkedHashMap<>();
    // Counted stats by name: kills, runs, PvP wins, achievements done...
    public final Map<String, Integer> stats = new ConcurrentHashMap<>();
    // Where each setup item sits in the inventory, by slot: gear:sword, setup:totem, menu
    public final Map<Integer, String> layout = new ConcurrentHashMap<>();
    // Kinds of gauntlet_owned rows
    public static final String ABILITY = "ability";
    public static final String PET = "pet";
    public static final String RELIC = "relic";
    public static final String EQUIPPED = "equipped";
    public static final String CHARM = "charm";
    public static final String INFUSION = "infusion";
    // Charms paid for and waiting for the next run
    public final Set<String> charms = ConcurrentHashMap.newKeySet();
    // Core infusion levels, by gear
    public final Map<String, Integer> infusions = new ConcurrentHashMap<>();
    // Ability ranks bought past the first, by gear
    public final Map<String, Integer> abilities = new ConcurrentHashMap<>();
    // Pets owned and their experience
    public final Map<String, Integer> pets = new ConcurrentHashMap<>();
    // Relics found
    public final Set<String> relics = ConcurrentHashMap.newKeySet();
    // What is equipped: "pet:fox", "relic:rot_crown"
    public final Set<String> equipped = ConcurrentHashMap.newKeySet();
    // The last runs, newest first, at most HISTORY
    public static final int HISTORY = 10;
    public final List<RunRecord> history = new ArrayList<>();

    public boolean owns(String gearId) {
        return gear.containsKey(gearId);
    }

    public int level(String gearId) {
        return gear.getOrDefault(gearId, -1);
    }

    public int talent(String id) {
        return talents.getOrDefault(id, 0);
    }

    // A gauntlet_owned row, as it is loaded
    public void own(String kind, String id, int value) {
        switch (kind) {
            case ABILITY -> abilities.put(id, value);
            case PET -> pets.put(id, value);
            case RELIC -> relics.add(id);
            case EQUIPPED -> equipped.add(id);
            case CHARM -> charms.add(id);
            case INFUSION -> infusions.put(id, value);
            default -> { }
        }
    }

    // An ability's rank, 1 until one is bought
    public int abilityRank(String gear) {
        return Math.max(1, abilities.getOrDefault(gear, 1));
    }

    // The one pet out, null with none
    public String activePet() {
        for (String key : equipped) if (key.startsWith(PET + ":")) return key.substring(PET.length() + 1);
        return null;
    }

    public List<String> equippedRelics() {
        List<String> out = new ArrayList<>();
        for (String key : equipped) if (key.startsWith(RELIC + ":")) out.add(key.substring(RELIC.length() + 1));
        return out;
    }

    public int stat(String name) {
        return stats.getOrDefault(name, 0);
    }

    // A finished run at the front of the history, the oldest past HISTORY gone
    public void record(RunRecord run) {
        history.addFirst(run);
        while (history.size() > HISTORY) history.removeLast();
    }

    // Takes a price if it can be paid. Null if it was, otherwise what is missing
    public String pay(int shards, int cores) {
        if (this.shards < shards) return "You need " + (shards - this.shards) + " more Shards";
        if (this.cores < cores) return "You need " + (cores - this.cores) + " more Cores";
        this.shards -= shards;
        this.cores -= cores;
        return null;
    }
}
