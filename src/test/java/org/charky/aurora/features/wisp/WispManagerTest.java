package org.charky.aurora.features.wisp;

import org.charky.aurora.core.models.PetModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WispManagerTest {
    private static PetModel coalPet() {
        PetModel pet = new PetModel();
        pet.fortune = 1;
        pet.xp_boost = 3;
        pet.coin_boost = 3;
        return pet;
    }

    @Test
    void eachLevelAddsATenthOfWhatThePetGives() {
        PetModel pet = coalPet();
        assertEquals(3.0, WispManager.statAt(pet, "xp_boost", 1), 1e-9);
        assertEquals(3.0 * 1.9, WispManager.statAt(pet, "xp_boost", 10), 1e-9);
        assertEquals(1.0 * (1 + 0.1 * (WispManager.MAX_LEVEL - 1)), WispManager.statAt(pet, "fortune", WispManager.MAX_LEVEL), 1e-9);
        assertEquals(0, WispManager.statAt(pet, "luck", 5));
    }

    @Test
    void petLevelsNeedMoreXpEachTime() {
        for (int level = 1; level < WispManager.MAX_LEVEL; level++) {
            assertTrue(WispManager.xpForNext(level + 1) > WispManager.xpForNext(level));
        }
    }
}
