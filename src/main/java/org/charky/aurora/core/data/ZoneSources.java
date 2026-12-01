package org.charky.aurora.core.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Which zones each mine block and mob belong to, from the blocks and mobs lists in
// upgrades.yml. A mob can live in more than one zone (the Scarab Zealot is in the
// Canyons and the Ruins), so each maps to every zone that has it, in zones.csv order
public class ZoneSources {
    private final Map<String, List<String>> blocks;
    private final Map<String, List<String>> mobs;

    private ZoneSources(Map<String, List<String>> blocks, Map<String, List<String>> mobs) {
        this.blocks = blocks;
        this.mobs = mobs;
    }

    public static ZoneSources none() {
        return new ZoneSources(Map.of(), Map.of());
    }

    // Empty for a block no zone mines
    public List<String> zonesOfBlock(String blockId) {
        return blockId == null ? List.of() : blocks.getOrDefault(blockId.toLowerCase(), List.of());
    }

    // Whether any block is mined in a zone, so the zone has a mine
    public boolean hasMine(String zone) {
        if (zone == null) return false;
        return blocks.values().stream().anyMatch(zones -> zones.contains(zone.toLowerCase()));
    }

    // Every block mined in a zone, empty for a zone with no mine
    public List<String> blocksOfZone(String zone) {
        if (zone == null) return List.of();
        return blocks.entrySet().stream().filter(entry -> entry.getValue().contains(zone.toLowerCase()))
                .map(Map.Entry::getKey).sorted().toList();
    }

    // Every mob of a zone, empty for a zone with none
    public List<String> mobsOfZone(String zone) {
        if (zone == null) return List.of();
        return mobs.entrySet().stream().filter(entry -> entry.getValue().contains(zone.toLowerCase()))
                .map(Map.Entry::getKey).sorted().toList();
    }

    // Empty for a mob no zone has, a gauntlet mob or a boss summoned with a key
    public List<String> zonesOfMob(String mobId) {
        return mobId == null ? List.of() : mobs.getOrDefault(mobId.toLowerCase(), List.of());
    }

    public static class Builder {
        private final Map<String, List<String>> blocks = new HashMap<>();
        private final Map<String, List<String>> mobs = new HashMap<>();

        public void add(String zone, List<String> blockIds, List<String> mobIds) {
            if (blockIds != null) blockIds.forEach(id -> blocks.computeIfAbsent(id.toLowerCase(), key -> new ArrayList<>()).add(zone));
            if (mobIds != null) mobIds.forEach(id -> mobs.computeIfAbsent(id.toLowerCase(), key -> new ArrayList<>()).add(zone));
        }

        public ZoneSources build() {
            Map<String, List<String>> blockCopy = new HashMap<>();
            blocks.forEach((id, zones) -> blockCopy.put(id, List.copyOf(zones)));
            Map<String, List<String>> mobCopy = new HashMap<>();
            mobs.forEach((id, zones) -> mobCopy.put(id, List.copyOf(zones)));
            return new ZoneSources(Map.copyOf(blockCopy), Map.copyOf(mobCopy));
        }
    }
}
