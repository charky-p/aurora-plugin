package org.charky.aurora.core.models;

import java.util.ArrayList;
import java.util.List;

// A daily quest slot, or the bonus for finishing them all, see quest_dailies.csv
public class QuestDailyModel {
    // slot or bonus
    public String kind;
    public String name;
    public int minutes;
    // Its target for each type, playtime in minutes
    public int blocks;
    public int one_block;
    public int mobs;
    public int one_mob;
    public int playtime;
    // Coins paid as minutes of the region's coins_per_minute
    public double coin_minutes;
    public int essence;
    // One of these at random (boosters.csv)
    public List<String> boosters = new ArrayList<>();

    public boolean bonus() {
        return "bonus".equals(kind);
    }

    // The target for a type, 0 for one it does not know
    public int goal(String type) {
        return switch (type) {
            case "blocks" -> blocks;
            case "one_block" -> one_block;
            case "mobs" -> mobs;
            case "one_mob" -> one_mob;
            case "playtime" -> playtime;
            default -> 0;
        };
    }
}
