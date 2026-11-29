package org.charky.aurora.features.perk;

import org.bukkit.Material;

// Permanent upgrades bought with Essence in /shop, one level at a time. Each level
// costs more than the last: level n costs costStep * n. Only utility is sold: dash, double jump,
// mounts and the Keyring. Pure numbers, tested directly
public enum Perk {
    // Not sold any more, they change how fast the game goes. Levels bought still count
    // Half a heart a level, 20 levels doubles the player's health
    VITALITY("vitality", "<red><b>Vitality", Material.GOLDEN_APPLE, 20, 50,
            "+half a heart of health per level", false),
    // A crit doubles what a mined block drops, 100 levels makes every block a crit
    CRIT_RATE("crit_rate", "<yellow><b>Crit Rate", Material.DIAMOND_PICKAXE, 100, 10,
            "+1% chance per level for a mined block to drop double", false),
    // Utility, bought once each. None of them makes a zone faster to finish
    // Keys found before can then be taken from Collections again
    KEYRING("keyring", "<gold><b>Keyring", Material.TRIAL_KEY, 1, 5_000,
            "take any key you have found before from Collections", true),
    DASH("dash", "<aqua><b>Dash", Material.FEATHER, 1, 2_500,
            "right click the Dash Feather to dash forward, click again for the feather", true),
    DOUBLE_JUMP("double_jump", "<green><b>Double Jump", Material.RABBIT_FOOT, 1, 4_000,
            "jump again in mid-air for a second jump, once until you land", true),
    // Mounts are bought once here; their Speed and Jump levels are bought on top with
    // Essence (MountManager). The horse and the camel are the zone shops' now: the horse's
    // perk remembers who bought it before, the camel's was refunded
    MOUNT_PIG("mount_pig", "<light_purple><b>Pig Mount", Material.CARROT_ON_A_STICK, 1, 1_000,
            "a pig to ride, called with its saddle", true),
    MOUNT_CHICKEN("mount_chicken", "<white><b>Chicken Mount", Material.FEATHER, 1, 1_500,
            "a chicken to ride that floats down from heights", true),
    MOUNT_DONKEY("mount_donkey", "<#C49A6C><b>Donkey Mount", Material.CHEST, 1, 2_000,
            "a steady donkey to ride", true),
    MOUNT_MULE("mount_mule", "<#8B5A2B><b>Mule Mount", Material.LEAD, 1, 2_500,
            "a mule, a little quicker than the donkey", true),
    MOUNT_CAMEL("mount_camel", "<yellow><b>Camel Mount", Material.CACTUS, 1, 4_000,
            "bought in the zone shops from The Dunes now", false),
    MOUNT_STRIDER("mount_strider", "<red><b>Strider Mount", Material.WARPED_FUNGUS_ON_A_STICK, 1, 5_000,
            "a strider that walks on lava", true),
    MOUNT_SKELETON("mount_skeleton", "<gray><b>Skeleton Horse Mount", Material.BONE, 1, 6_000,
            "a skeleton horse that rides underwater", true),
    MOUNT_ZOMBIE_HORSE("mount_zombie_horse", "<dark_green><b>Zombie Horse Mount", Material.ROTTEN_FLESH, 1, 7_000,
            "an undead horse that keeps going through water", true),
    MOUNT_GHAST("mount_ghast", "<white><b>Happy Ghast Mount", Material.WHITE_HARNESS, 1, 8_000,
            "a happy ghast that flies where you look", true),
    MOUNT_NAUTILUS("mount_nautilus", "<dark_aqua><b>Nautilus Mount", Material.NAUTILUS_SHELL, 1, 9_000,
            "a nautilus that swims where you look underwater", true),
    MOUNT_PHANTOM("mount_phantom", "<dark_aqua><b>Phantom Mount", Material.PHANTOM_MEMBRANE, 1, 12_000,
            "the fastest flyer: goes where you look while you hold forward", true),
    MOUNT_HORSE("mount_horse", "<gold><b>Horse Mount", Material.SADDLE, 1, 3_000,
            "bought in the zone shops from the Oak Grove now", false);

    private final String id;
    private final String display;
    private final Material icon;
    private final int maxLevel;
    private final int costStep;
    private final String effect;
    private final boolean sold;

    Perk(String id, String display, Material icon, int maxLevel, int costStep, String effect, boolean sold) {
        this.id = id;
        this.display = display;
        this.icon = icon;
        this.maxLevel = maxLevel;
        this.costStep = costStep;
        this.effect = effect;
        this.sold = sold;
    }

    // What buying this level costs, coming from the level below it
    public int cost(int level) {
        return costStep * level;
    }

    // Null for an id saved by a perk that no longer exists
    public static Perk byId(String id) {
        for (Perk perk : values()) {
            if (perk.id.equalsIgnoreCase(id)) return perk;
        }
        return null;
    }

    public String id() { return id; }
    public String display() { return display; }
    public Material icon() { return icon; }
    public int maxLevel() { return maxLevel; }
    public String effect() { return effect; }
    public boolean sold() { return sold; }

    // The mount a perk gives, null for every other perk
    public String mount() {
        return id.startsWith("mount_") ? id.substring("mount_".length()) : null;
    }
}
