package org.charky.aurora.features.quest;

// One of a player's dailies: the slot it fills (quest_dailies.csv), the day it was
// rolled for, its type (blocks, one_block, mobs, one_mob or playtime), the block or
// mob it asks for (null for the others), how far along and what it pays
public class Daily {
    public final String slot;
    public final String day;
    public final String kind;
    public final String target;
    public final int goal;
    public final double coins;
    public final int essence;
    private int progress;

    public Daily(String slot, String day, String kind, String target, int goal, int progress, double coins, int essence) {
        this.slot = slot;
        this.day = day;
        this.kind = kind;
        this.target = target;
        this.goal = goal;
        this.progress = progress;
        this.coins = coins;
        this.essence = essence;
    }

    public int progress() {
        return progress;
    }

    public boolean done() {
        return progress >= goal;
    }

    // Adds to it, true when this finished it
    boolean add(int amount) {
        if (done()) return false;
        progress = Math.min(goal, progress + amount);
        return done();
    }
}
