package org.charky.aurora.core.models;

// A booster a player can own and turn on, see boosters.csv
public class BoosterModel {
    public String name;
    // xp, coins, fortune or essence
    public String stat;
    // personal (amount adds to the player's own boost) or global (amount multiplies everyone's)
    public String scope;
    public double amount;
    public int minutes;
    public String icon;

    public boolean global() {
        return "global".equals(scope);
    }
}
