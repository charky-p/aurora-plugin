package org.charky.aurora.features.gauntlet;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GauntletExtrasTest {
    @Test
    void theExpectedPotCountsKillsBossesAndClears() {
        List<GauntletData.Floor> floors = List.of(
                new GauntletData.Floor(Map.of("g_rotter", 3), 1.0, 1, 1, 4, 0),
                new GauntletData.Floor(Map.of("g_rot_king", 1, "g_rotter", 4), 2.0, 10, 2, 10, 1));
        GauntletData data = new GauntletData(floors, Map.of(), List.of(), Map.of(), List.of(), List.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), Map.of(), List.of(), Map.of(), List.of(), List.of(), Map.of());
        // Floor 1: 3 kills at 1 and a clear of 4. Floor 2: the boss at 5 kills of 2, 4 kills of 2, a clear of 10
        assertEquals(7, data.expectedPot(1));
        assertEquals(35, data.expectedPot(2));
    }

    @Test
    void parsesEverySection() {
        Map<String, Object> root = Map.of(
                "merchant", Map.of("heal", Map.of("name", "Full Heal", "icon", "APPLE", "description", "d", "kind", "item:GOLDEN_APPLE:2",
                        "price", 15, "weight", 30)),
                "abilities", Map.of("sword", Map.of("kind", "dash", "name", "Blade Dash", "description", "d", "damage", 150,
                        "cooldown", 12, "radius", 6)),
                "ability_ranks", List.of(Map.of("rank", 1, "shards", 0, "cores", 0), Map.of("rank", 2, "shards", 500, "cores", 0)),
                "pets", Map.of("fox", Map.of("name", "Fox", "entity", "FOX", "description", "d", "stat", "shards", "base", 2,
                        "per_level", 0.5, "shards", 3000, "boss", "", "chance", 0)),
                "relics", Map.of("crown", Map.of("name", "Crown", "boss", "g_rot_king", "icon", "GOLDEN_HELMET", "description", "d",
                        "stat", "orb", "amount", 10)));
        GauntletExtras extras = GauntletExtras.parse(root);
        GauntletExtras.Ware ware = extras.merchant().get("heal");
        assertEquals("item", ware.type());
        assertEquals("GOLDEN_APPLE", ware.arg(0));
        assertEquals("2", ware.arg(1));
        assertEquals(150, extras.abilities().get("sword").damage());
        assertEquals(2, extras.maxAbilityRank());
        assertEquals(500, extras.abilityRank(2).shards());
        // Level 1 is the base, every level after adds per_level
        assertEquals(2, extras.pets().get("fox").bonus(1), 1e-9);
        assertEquals(14, extras.pets().get("fox").bonus(25), 1e-9);
        assertEquals("orb", extras.relics().get("crown").stat());
        assertTrue(GauntletExtras.parse(Map.of()).merchant().isEmpty());
    }
}
