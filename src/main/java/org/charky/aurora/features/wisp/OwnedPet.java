package org.charky.aurora.features.wisp;

// One pet a player owns: which kind, its rarity (pet_rarities.csv), its level and XP
// into it, and the wisp slot it is in (-1 when it is not carried). Changed on the main
// thread only
public final class OwnedPet {
    private final int id;
    private final String pet;
    private final String rarity;
    private int level;
    private long xp;
    private int slot;

    public OwnedPet(int id, String pet, String rarity, int level, long xp, int slot) {
        this.id = id;
        this.pet = pet;
        this.rarity = rarity == null ? "common" : rarity;
        this.level = level;
        this.xp = xp;
        this.slot = slot;
    }

    public String rarity() {
        return rarity;
    }

    public int id() {
        return id;
    }

    public String pet() {
        return pet;
    }

    public int level() {
        return level;
    }

    public long xp() {
        return xp;
    }

    public int slot() {
        return slot;
    }

    public boolean carried() {
        return slot >= 0;
    }

    void setProgress(int level, long xp) {
        this.level = level;
        this.xp = xp;
    }

    void setSlot(int slot) {
        this.slot = slot;
    }
}
