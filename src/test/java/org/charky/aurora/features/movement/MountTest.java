package org.charky.aurora.features.movement;

import org.charky.aurora.features.perk.Perk;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountTest {
    // Every mount perk sold has a mount to spawn, or its saddle does nothing
    @Test
    void everyMountPerkHasAMount() {
        for (Perk perk : Perk.values()) {
            if (perk.mount() != null) assertNotNull(Mount.byId(perk.mount()), perk.id());
        }
    }

    // Each Speed and Jump level is faster or higher, and a level past the top counts as the top
    @Test
    void levelsGetFaster() {
        for (Mount mount : Mount.values()) {
            for (int level = 1; level <= mount.speedLevels(); level++) {
                assertTrue(mount.speed(level) > mount.speed(level - 1), mount.name());
            }
            assertEquals(mount.speed(mount.speedLevels()), mount.speed(mount.speedLevels() + 5));
            for (int level = 1; level <= mount.jumpLevels(); level++) {
                assertTrue(mount.jump(level) > mount.jump(level - 1), mount.name());
            }
        }
    }

    // The top horse beats vanilla's best (speed 0.3375, jump 1.0) without being silly
    @Test
    void theTopHorseBeatsVanilla() {
        double speed = Mount.HORSE.speed(Mount.HORSE_SPEED_LEVELS);
        double jump = Mount.HORSE.jump(Mount.HORSE_JUMP_LEVELS);
        assertTrue(speed > 0.3375 && speed <= 0.5, "speed " + speed);
        assertTrue(jump > 1.0 && jump <= 1.2, "jump " + jump);
    }
}
