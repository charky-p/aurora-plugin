package org.charky.aurora.common.util;

import org.bukkit.NamespacedKey;

public final class DataKeys {
    private DataKeys() {
    }

    public static final NamespacedKey SPAWNER_KEY = new NamespacedKey("aurora", "spawner_id");
    public static final NamespacedKey MOB_KEY = new NamespacedKey("aurora", "mob_id");
    public static final NamespacedKey TRADER_KEY = new NamespacedKey("aurora", "trader_id");
    public static final NamespacedKey TRADER_SPOT_KEY = new NamespacedKey("aurora", "trader_spot");
    public static final NamespacedKey ITEM_KEY = new NamespacedKey("aurora", "item_id");
    // On an item drawn from a player's tool levels, which tool it is
    public static final NamespacedKey TOOL_KEY = new NamespacedKey("aurora", "tool_id");
    // Whose tool it is, a player UUID: nobody else can use it (ToolBinding)
    public static final NamespacedKey OWNER_KEY = new NamespacedKey("aurora", "tool_owner");
    // Every stat an item has, see ItemStats
    public static final NamespacedKey STAT_KEY = new NamespacedKey("aurora", "stats");
    public static final NamespacedKey HEALTH_KEY = new NamespacedKey("aurora", "health");
    public static final NamespacedKey MAX_HEALTH_KEY = new NamespacedKey("aurora", "max_health");
    public static final NamespacedKey LAST_ATTACK_KEY = new NamespacedKey("aurora", "last_attack");
    // What a burn tick deals a mob set alight by Fire Aspect or Flame, who did it and until when
    public static final NamespacedKey BURN_KEY = new NamespacedKey("aurora", "burn");
    public static final NamespacedKey BURN_BY_KEY = new NamespacedKey("aurora", "burn_by");
    public static final NamespacedKey BURN_UNTIL_KEY = new NamespacedKey("aurora", "burn_until");
    public static final NamespacedKey BLOODLUST_STACKS_KEY = new NamespacedKey("aurora", "bloodlust_stacks");
    public static final NamespacedKey BLOODLUST_UNTIL_KEY = new NamespacedKey("aurora", "bloodlust_until");
    public static final NamespacedKey SUSTENANCE_KEY = new NamespacedKey("aurora", "sustenance_progress");
}
