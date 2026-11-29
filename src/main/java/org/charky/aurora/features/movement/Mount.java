package org.charky.aurora.features.movement;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;

// Every mount, by its id (the perk id without "mount_"): what it spawns as, how it is
// steered, and its speed and jump from level 0 to its top Speed and Jump levels. The
// horse and the camel are levelled in the zone shops (their saddles are tools with
// Gallop, and Leap and armour for the horse), every other mount with Essence in /shop
enum Mount {
    PIG("pig", EntityType.PIG, Steering.WALK, 0.30, 0.50),
    CHICKEN("chicken", EntityType.CHICKEN, Steering.WALK, 0.26, 0.42),
    DONKEY("donkey", EntityType.DONKEY, Steering.VANILLA, 0.20, 0.32, 0.50, 0.80, Integer.MAX_VALUE),
    MULE("mule", EntityType.MULE, Steering.VANILLA, 0.21, 0.33, 0.50, 0.80, Integer.MAX_VALUE),
    CAMEL("camel", EntityType.CAMEL, Steering.VANILLA, 0.12, 0.20),
    STRIDER("strider", EntityType.STRIDER, Steering.WALK, 0.18, 0.36),
    // Speed 0.24 to 0.45 (vanilla's best horse 0.3375) and jump 0.7 to 1.15 (vanilla's
    // best 1.0), over 12 Gallop and 8 Leap levels. Swims from Gallop 6
    HORSE("horse", EntityType.HORSE, Steering.VANILLA, 0.24, 0.45, 0.70, 1.15, 6),
    SKELETON("skeleton", EntityType.SKELETON_HORSE, Steering.VANILLA, 0.36, 0.48, 0.90, 1.10, 0),
    ZOMBIE_HORSE("zombie_horse", EntityType.ZOMBIE_HORSE, Steering.VANILLA, 0.26, 0.40, 0.70, 1.00, 0),
    GHAST("ghast", EntityType.HAPPY_GHAST, Steering.VANILLA_FLYING, 0.05, 0.11),
    NAUTILUS("nautilus", EntityType.NAUTILUS, Steering.SWIM, 0.30, 0.70),
    PHANTOM("phantom", EntityType.PHANTOM, Steering.FLY, 0.60, 1.15);

    // How a mount moves, and so what its speeds mean
    enum Steering {
        // Steered here each tick, walking where the rider looks and presses. Speeds are blocks a tick
        WALK,
        // Steered here each tick, flying where the rider looks. Speeds are blocks a tick
        FLY,
        // Flying where the rider looks, but only in water; slow out of it. Blocks a tick
        SWIM,
        // Steered the vanilla way. Speeds are its movement speed attribute
        VANILLA,
        // Steered the vanilla way in the air. Speeds are its flying speed attribute
        VANILLA_FLYING
    }

    // Speed and Jump levels bought with Essence; the horse's come from its tool (12 and 8)
    static final int SPEED_LEVELS = 10;
    static final int JUMP_LEVELS = 5;
    static final int HORSE_SPEED_LEVELS = 12;
    static final int HORSE_JUMP_LEVELS = 8;
    private static final int NEVER = Integer.MAX_VALUE;

    private final String id;
    private final EntityType type;
    private final Steering steering;
    private final double speedMin;
    private final double speedMax;
    private final double jumpMin;
    private final double jumpMax;
    // The Speed level from which it keeps its rider in deep water
    private final int swimsFrom;

    Mount(String id, EntityType type, Steering steering, double speedMin, double speedMax) {
        this(id, type, steering, speedMin, speedMax, -1, -1, NEVER);
    }

    Mount(String id, EntityType type, Steering steering, double speedMin, double speedMax, double jumpMin, double jumpMax,
          int swimsFrom) {
        this.id = id;
        this.type = type;
        this.steering = steering;
        this.speedMin = speedMin;
        this.speedMax = speedMax;
        this.jumpMin = jumpMin;
        this.jumpMax = jumpMax;
        this.swimsFrom = swimsFrom;
    }

    // Null for a saddle of a mount that no longer exists
    static Mount byId(String id) {
        for (Mount mount : values()) {
            if (mount.id.equalsIgnoreCase(id)) return mount;
        }
        return null;
    }

    String id() {
        return id;
    }

    EntityType type() {
        return type;
    }

    Steering steering() {
        return steering;
    }

    int speedLevels() {
        return this == HORSE ? HORSE_SPEED_LEVELS : SPEED_LEVELS;
    }

    int jumpLevels() {
        return !hasJump() ? 0 : this == HORSE ? HORSE_JUMP_LEVELS : JUMP_LEVELS;
    }

    double speed(int level) {
        return speedMin + (speedMax - speedMin) * Math.clamp(level, 0, speedLevels()) / speedLevels();
    }

    boolean hasJump() {
        return jumpMin >= 0;
    }

    double jump(int level) {
        return jumpMin + (jumpMax - jumpMin) * Math.clamp(level, 0, jumpLevels()) / Math.max(1, jumpLevels());
    }

    boolean swims(int speedLevel) {
        return speedLevel >= swimsFrom;
    }

    // The nautilus wears armour that shows its Speed level: copper at 2, iron 4, gold 6,
    // diamond 8, netherite 10. Null for none
    Material nautilusArmour(int speedLevel) {
        if (this != NAUTILUS) return null;
        if (speedLevel >= 10) return Material.NETHERITE_NAUTILUS_ARMOR;
        if (speedLevel >= 8) return Material.DIAMOND_NAUTILUS_ARMOR;
        if (speedLevel >= 6) return Material.GOLDEN_NAUTILUS_ARMOR;
        if (speedLevel >= 4) return Material.IRON_NAUTILUS_ARMOR;
        if (speedLevel >= 2) return Material.COPPER_NAUTILUS_ARMOR;
        return null;
    }
}
