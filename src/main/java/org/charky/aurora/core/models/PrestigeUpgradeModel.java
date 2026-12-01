package org.charky.aurora.core.models;

// A prestige upgrade, see prestige_upgrades.csv: bought with prestige tokens, kept for good
public class PrestigeUpgradeModel {
    public String name;
    public String icon;
    public String description;
    // pick_levels, xp_coins or pet_xp
    public String effect;
    public double per_level;
    public int max;
    public double base_cost;
    public double growth;

    // Tokens for the level after this one
    public int cost(int level) {
        return (int) Math.ceil(base_cost * Math.pow(growth, level));
    }
}
