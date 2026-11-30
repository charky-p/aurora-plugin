package org.charky.aurora.core.data;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// The region each zone belongs to, in zones.csv order, which regions are marked
// released in regions.csv, and the player level each zone's region needs. Players are
// only shown released regions
public class Regions {
    private final Map<String, String> zoneRegions;
    private final Set<String> released;
    private final Map<String, Integer> zoneLevels;
    private final Map<String, Integer> zonePrestige;

    // zoneRegions is zone id -> region, both lower case
    public Regions(Map<String, String> zoneRegions, Set<String> released) {
        this(zoneRegions, released, Map.of(), Map.of());
    }

    // zoneLevels is zone id -> the level its region needs
    // zonePrestige is zone id -> the prestige its region needs
    public Regions(Map<String, String> zoneRegions, Set<String> released, Map<String, Integer> zoneLevels,
                   Map<String, Integer> zonePrestige) {
        this.zoneRegions = Collections.unmodifiableMap(new LinkedHashMap<>(zoneRegions));
        this.released = Set.copyOf(released);
        this.zoneLevels = Map.copyOf(zoneLevels);
        this.zonePrestige = Map.copyOf(zonePrestige);
    }

    // The prestige a zone needs: its region's, 0 for an unknown zone
    public int prestigeFor(String zoneId) {
        return zoneId == null ? 0 : zonePrestige.getOrDefault(zoneId.toLowerCase(), 0);
    }

    public int prestigeOfRegion(String region) {
        if (region == null) return 0;
        return zonesOf(region.toLowerCase()).stream().mapToInt(this::prestigeFor).min().orElse(0);
    }

    // Whether a player at this level and prestige may play a zone
    public boolean reached(String zoneId, int level, int prestige) {
        return level >= levelFor(zoneId) && prestige >= prestigeFor(zoneId);
    }

    public static Regions none() {
        return new Regions(Map.of(), Set.of());
    }

    // The player level a region needs: its first zone's, 0 for one with no zones
    public int levelOfRegion(String region) {
        if (region == null) return 0;
        return zonesOf(region.toLowerCase()).stream().mapToInt(this::levelFor).min().orElse(0);
    }

    // The player level a zone needs: its region's, 0 for an unknown zone
    public int levelFor(String zoneId) {
        return zoneId == null ? 0 : zoneLevels.getOrDefault(zoneId.toLowerCase(), 0);
    }

    // The region a zone is part of, as zones.csv names it, empty for an unknown zone
    public String of(String zoneId) {
        return zoneRegions.getOrDefault(zoneId, "");
    }

    public boolean isReleased(String region) {
        return region != null && released.contains(region.toLowerCase());
    }

    public boolean isZoneReleased(String zoneId) {
        return isReleased(of(zoneId));
    }

    // The released zones in zones.csv order
    public List<String> releasedZones() {
        return zoneRegions.keySet().stream().filter(this::isZoneReleased).toList();
    }

    public List<String> zonesOf(String region) {
        return zoneRegions.entrySet().stream().filter(entry -> entry.getValue().equals(region))
                .map(Map.Entry::getKey).toList();
    }

    // The region a CSV region column means: the region itself (gormak) or one of its
    // zones (gormak_city). Null for one that is no region, like fishing
    public String fromColumn(String column) {
        if (column == null || column.isBlank()) return null;
        String best = null;
        for (String region : zoneRegions.values()) {
            if ((column.equals(region) || column.startsWith(region + "_")) && (best == null || region.length() > best.length())) {
                best = region;
            }
        }
        return best;
    }

    // Something from a CSV region column players are shown: no region at all, or a
    // released one. A column that names no region, like fishing, is switched off
    public boolean isColumnReleased(String column) {
        if (column == null || column.isBlank()) return true;
        return isReleased(fromColumn(column));
    }
}
