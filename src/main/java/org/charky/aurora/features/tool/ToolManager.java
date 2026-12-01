package org.charky.aurora.features.tool;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.persistence.PersistentDataType;
import org.charky.aurora.common.util.DataKeys;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.database.Database;
import org.charky.aurora.core.database.ToolStore;
import org.charky.aurora.features.tool.Realms.Realm;
import org.charky.aurora.common.util.Swaps;
import org.charky.aurora.features.loadout.LoadoutData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

// Tools that live on the player. A tool's stats are levels kept per player and per
// realm, see ToolLevels. The item in the inventory is drawn from those levels and
// redrawn whenever they change or the player moves to another realm, so the same
// pick is one thing in the overworld and another in a mini world. Everything that
// reads an enchant still reads it off the item, which always shows the levels of
// whoever holds it, where they are: an item passed to someone else becomes theirs
public class ToolManager implements Listener, LoadoutData {
    private final Aurora plugin;
    private final DataRegistry registry;
    private final Database db;
    private final ToolStore store;
    // uuid -> realm -> tool -> stat -> level
    private final Map<UUID, Map<String, Map<String, Map<String, Integer>>>> levels;

    // The armour trim a player chose in /customise, null for none. Looks only
    private Function<Player, ArmorTrim> trims = player -> null;
    public void setTrims(Function<Player, ArmorTrim> trims) {
        this.trims = trims;
    }

    // The material a player picked to show, for armour (true) or tools, null for the best owned
    private BiFunction<Player, Boolean, String> looks = (player, armor) -> null;

    public void setLooks(BiFunction<Player, Boolean, String> looks) {
        this.looks = looks;
    }

    // Whether any tool of the kind, armour or not, has this material or a later one where
    // the player stands. What unlocks a look
    public boolean ownsMaterial(Player player, boolean armor, String material) {
        Realm realm = realmOf(player);
        if (realm == null) return false;
        for (String id : registry.getToolIds()) {
            ToolType tool = registry.getToolType(id);
            if (tool == null || armor != ARMOR_KIND.equals(tool.kind())) continue;
            int wanted = ToolLevels.materialLevel(tool.materials(), material);
            if (wanted < 0 || !owns(player.getUniqueId(), id)) continue;
            if (effective(player.getUniqueId(), realm, id).getOrDefault(ToolLevels.MATERIAL, 0) >= wanted) return true;
        }
        return false;
    }

    private static final String ARMOR_KIND = "armor";

    public ToolManager(Aurora plugin, Database db, ToolStore store) {
        this.plugin = plugin;
        this.registry = plugin.getRegistry();
        this.db = db;
        this.store = store;
        this.levels = store.loadAll();
    }

    // The realm a player is in, null only when realms.csv is empty
    public Realm realmOf(Player player) {
        return registry.getRealms().ofWorld(player.getWorld().getName());
    }

    // What a player has bought in one realm alone
    public int level(UUID uuid, String realm, String tool, String stat) {
        return own(uuid, realm, tool).getOrDefault(stat, 0);
    }

    private Map<String, Integer> own(UUID uuid, String realm, String tool) {
        return levels.getOrDefault(uuid, Map.of()).getOrDefault(realm, Map.of()).getOrDefault(tool, Map.of());
    }

    // What the tool has in a realm, with every realm that one builds on
    public Map<String, Integer> effective(UUID uuid, Realm realm, String tool) {
        List<Map<String, Integer>> chain = new ArrayList<>();
        for (Realm link : registry.getRealms().chain(realm)) chain.add(own(uuid, link.id(), tool));
        return ToolLevels.combine(chain);
    }

    // A tool the player has anything in, here or in a realm this one builds on
    public boolean has(Player player, ToolType tool) {
        Realm realm = realmOf(player);
        if (realm == null) return false;
        for (Realm link : registry.getRealms().chain(realm)) {
            if (levels.getOrDefault(player.getUniqueId(), Map.of()).getOrDefault(link.id(), Map.of())
                    .containsKey(tool.id())) return true;
        }
        return false;
    }

    // Sets what the tool has in a realm, counting the realms it builds on: an enchant is
    // their sum, so the realm's own level becomes the rest, never below 0; the material
    // is the furthest along, so it is kept as given. The total it comes to
    public int setTotal(UUID uuid, Realm realm, String tool, String stat, int total) {
        int own = own(uuid, realm.id(), tool).getOrDefault(stat, 0);
        int others = effective(uuid, realm, tool).getOrDefault(stat, 0) - own;
        int level = stat.equals(ToolLevels.MATERIAL) ? total : Math.max(0, total - others);
        set(uuid, realm.id(), tool, stat, level);
        return effective(uuid, realm, tool).getOrDefault(stat, 0);
    }

    public void set(UUID uuid, String realm, String tool, String stat, int level) {
        put(uuid, realm, tool, stat, level);

        Player player = Bukkit.getPlayer(uuid);
        if (player != null) refresh(player);
    }

    // Every level in every realm goes, and the player is handed plain starter tools
    public void reset(Player player) {
        UUID uuid = player.getUniqueId();
        levels.remove(uuid);
        db.async(() -> store.deleteAll(uuid));

        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (toolId(inventory.getItem(slot)) != null) inventory.setItem(slot, null);
        }
        giveStarters(player);
    }

    // Every tool as a player has it on reaching a zone, or on finishing it: every level
    // in every realm goes, each zone played before it (and the zone itself when finished)
    // is bought out in full, and every tool that leaves them is handed over
    public void setToZone(Player player, UpgradeZone zone, boolean finished) {
        UUID uuid = player.getUniqueId();
        levels.remove(uuid);
        db.async(() -> store.deleteAll(uuid));

        List<String> bought = new ArrayList<>(zone.before());
        if (finished) bought.add(zone.id());
        for (String id : bought) {
            UpgradeZone played = registry.getUpgradeZone(id);
            if (played == null) continue;
            for (UpgradeZone.Step step : played.steps()) {
                if (step.level() > level(uuid, played.realm(), step.tool(), step.stat())) {
                    put(uuid, played.realm(), step.tool(), step.stat(), step.level());
                }
            }
        }

        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (toolId(inventory.getItem(slot)) != null) inventory.setItem(slot, null);
        }
        giveStarters(player);
        // Copied first: handing a tool over may store a level
        List<String> owned = new ArrayList<>();
        for (Map<String, Map<String, Integer>> realm : levels.getOrDefault(uuid, Map.of()).values()) {
            for (String id : realm.keySet()) if (!owned.contains(id)) owned.add(id);
        }
        for (String id : owned) {
            ToolType tool = registry.getToolType(id);
            if (tool != null && !tool.isSet()) give(player, tool);
        }
    }

    // Stores a level without redrawing anything
    private void put(UUID uuid, String realm, String tool, String stat, int level) {
        levels.computeIfAbsent(uuid, k -> new HashMap<>())
                .computeIfAbsent(realm, k -> new HashMap<>())
                .computeIfAbsent(tool, k -> new HashMap<>())
                .put(stat, level);
        db.async(() -> store.save(uuid, realm, tool, stat, level));
    }

    // Every starter tool the player does not carry. Armour goes on if the slot is free
    public void giveStarters(Player player) {
        int given = 0;
        for (ToolType tool : registry.getStarterTools()) {
            if (carries(player, tool)) continue;

            EquipmentSlot slot = registry.createTool(tool, Map.of(), null).getType().getEquipmentSlot();
            if (slot.isArmor() && player.getInventory().getItem(slot).getType().isAir()) {
                Realm realm = realmOf(player);
                if (realm != null && !has(player, tool)) put(player.getUniqueId(), realm.id(), tool.id(), ToolLevels.MATERIAL, 0);
                player.getInventory().setItem(slot, build(player, tool));
                given++;
            } else if (give(player, tool)) {
                given++;
            }
        }
        if (given == 0) TextUtils.send(player, "<gray>You already carry all of your tools.");
        else player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1f);
    }

    // The tool as this player has it where they stand. An armour piece takes its level
    // from the Armour (ToolType.ARMOR_SET), which the zones sell for every piece at once.
    // The item names its owner, so nobody else can use it (ToolBinding)
    public ItemStack build(Player player, ToolType tool) {
        Realm realm = realmOf(player);
        Map<String, Integer> stats = realm == null ? Map.of() : effective(player.getUniqueId(), realm, tool.id());
        if (realm != null && ARMOR_KIND.equals(tool.kind())) {
            int armor = effective(player.getUniqueId(), realm, ToolType.ARMOR_SET).getOrDefault(ToolType.LEVEL, 0);
            if (armor > 0) {
                stats = new HashMap<>(stats);
                stats.merge(ToolType.LEVEL, armor, Integer::sum);
            }
        }
        ItemStack item = registry.createTool(tool, stats, realm, looks.apply(player, ARMOR_KIND.equals(tool.kind())));
        item.editMeta(meta -> meta.getPersistentDataContainer().set(DataKeys.OWNER_KEY, PersistentDataType.STRING,
                player.getUniqueId().toString()));

        // Only armour has an ArmorMeta, so this leaves every other tool alone
        ArmorTrim trim = trims.apply(player);
        if (trim != null) {
            item.editMeta(ArmorMeta.class, meta -> {
                meta.setTrim(trim);
                meta.addItemFlags(ItemFlag.HIDE_ARMOR_TRIM);
            });
        }
        return item;
    }

    // Hands the tool over, false if they carry it already or have no room. A set (the
    // Armour) is never an item of its own, so there is nothing to hand over
    public boolean give(Player player, ToolType tool) {
        if (tool.isSet()) return false;
        PlayerInventory inventory = player.getInventory();
        for (ItemStack item : inventory.getContents()) {
            if (tool.id().equals(toolId(item))) return false;
        }
        if (inventory.firstEmpty() == -1) return false;

        // Marks the tool as theirs, so the Armory lists it from now on
        Realm realm = realmOf(player);
        if (realm != null && !has(player, tool)) set(player.getUniqueId(), realm.id(), tool.id(), ToolLevels.MATERIAL, 0);

        inventory.addItem(build(player, tool));
        return true;
    }

    // Redraws every tool the player carries, armour and off hand included
    public void refresh(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            String id = toolId(inventory.getItem(slot));
            if (OLD_GOD_TOOL.equals(id)) {
                inventory.setItem(slot, null);
                continue;
            }
            // The grapple was once a shop item, one still carried becomes the tool, and theirs
            if (id == null && OLD_GRAPPLE.equals(DataRegistry.itemId(inventory.getItem(slot)))) {
                ToolType grapple = registry.getToolType(OLD_GRAPPLE);
                Realm realm = realmOf(player);
                if (grapple == null || realm == null) continue;
                if (!owns(player.getUniqueId(), OLD_GRAPPLE)) put(player.getUniqueId(), realm.id(), OLD_GRAPPLE, ToolLevels.MATERIAL, 0);
                inventory.setItem(slot, build(player, grapple));
                continue;
            }
            ToolType tool = registry.getToolType(id);
            if (tool != null) inventory.setItem(slot, build(player, tool));
        }
    }

    // The God Tool was taken out of the game, one still carried is removed when tools are redrawn
    private static final String OLD_GOD_TOOL = "god";
    // The grapple's item id from when it was sold as an item, and its tool id now
    private static final String OLD_GRAPPLE = "grapple";

    public boolean carries(Player player, ToolType tool) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (tool.id().equals(toolId(item))) return true;
        }
        return false;
    }

    // Bought or handed out once, in any realm. Owning a tool is having levels for it
    public boolean owns(UUID uuid, String tool) {
        for (Map<String, Map<String, Integer>> realm : levels.getOrDefault(uuid, Map.of()).values()) {
            if (realm.containsKey(tool)) return true;
        }
        return false;
    }

    // Null for anything that is not one of these tools
    public static String toolId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(DataKeys.TOOL_KEY, PersistentDataType.STRING);
    }

    // Whose tool this is, null for one drawn before tools named their owner
    public static UUID owner(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String owner = item.getItemMeta().getPersistentDataContainer().get(DataKeys.OWNER_KEY, PersistentDataType.STRING);
        try {
            return owner == null ? null : UUID.fromString(owner);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // A tool of someone else's, which this player may not use. Anything that is not
    // one of these tools, or an old one with no owner, is anyone's
    public static boolean someoneElses(Player player, ItemStack item) {
        if (toolId(item) == null) return false;
        UUID owner = owner(item);
        return owner != null && !owner.equals(player.getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onChangeWorld(PlayerChangedWorldEvent event) {
        refresh(event.getPlayer());
    }

    // Next tick, during the event the player is not in the world they respawn in
    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) refresh(player);
        });
    }

    // Trades what it holds for the player with their other loadout, see LoadoutManager
    @Override
    public void swapLoadout(Player player, UUID other) {
        Swaps.keys(levels, player.getUniqueId(), other);
    }
}
