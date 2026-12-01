package org.charky.aurora.features.tool;

import java.util.List;
import java.util.Map;

// A kind of tool from tools.csv: a pick, an axe, a sword, a piece of armour. The
// item is the vanilla name after the material, so IRON and PICKAXE make
// IRON_PICKAXE. Materials are in the order they are unlocked. perLevel is what one
// level of the tool gives (the shops sell levels: a pick level is +0.5 Efficiency and
// +0.2 Fortune). A set (the Armour) has no item: every armour piece reads its levels
public record ToolType(String id, String name, String kind, String item, List<String> materials, Map<String, Double> perLevel) {
    public static final String LEVEL = "level";
    public static final String SET = "set";
    // The tool every armour piece takes its level from
    public static final String ARMOR_SET = "armor";

    public boolean isSet() {
        return SET.equals(kind);
    }
}
