package org.charky.aurora.features.tool;

import net.kyori.adventure.text.Component;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.charky.aurora.common.loot.MenuItem;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.data.StatData;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.player.BackpackData;
import org.charky.aurora.features.tool.Realms.Realm;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

// The zones' upgrade shops: what a player can buy next for a tool, why a step is
// locked, buying it, and whether a zone, a region or the whole game is maxed. The
// levels themselves are ToolManager's
public class UpgradeShop {
    private final Aurora plugin;
    private final DataRegistry registry;
    private final ToolManager tools;

    // Told when a player buys the last upgrade a zone sells
    private ZoneMaxed onMaxed = (player, zoneId, region) -> {};
    // Told when a player opens a zone's upgrades, and when they buy one. The tutorial listens
    private BiConsumer<Player, String> onOpened = (player, zoneId) -> {};
    private BiConsumer<Player, String> onBought = (player, zoneId) -> {};
    // Told the step bought and whether it maxed the zone. The metrics listen
    private Purchase onPurchase = (player, zone, step, maxed) -> {};

    public interface ZoneMaxed {
        void accept(Player player, String zoneId, String region);
    }

    public interface Purchase {
        void accept(Player player, UpgradeZone zone, UpgradeZone.Step step, boolean zoneMaxed);
    }

    public UpgradeShop(Aurora plugin, ToolManager tools) {
        this.plugin = plugin;
        this.registry = plugin.getRegistry();
        this.tools = tools;
    }

    public void setOnMaxed(ZoneMaxed onMaxed) {
        this.onMaxed = onMaxed;
    }

    public void setOnOpened(BiConsumer<Player, String> onOpened) {
        this.onOpened = onOpened;
    }

    public void setOnBought(BiConsumer<Player, String> onBought) {
        this.onBought = onBought;
    }

    public void setOnPurchase(Purchase onPurchase) {
        this.onPurchase = onPurchase;
    }

    public ToolManager tools() {
        return tools;
    }

    // Null while the backpack is still loading
    public BackpackData backpackOf(Player player) {
        return plugin.getBackpackManager().get(player.getUniqueId());
    }

    // A zone's steps count against what the player has in the zone's own realm. The
    // unlock is 1 once the tool is theirs, in any realm
    private int own(Player player, UpgradeZone zone, String tool, String stat) {
        if (stat.equals(ToolLevels.UNLOCK)) return tools.owns(player.getUniqueId(), tool) ? 1 : 0;
        return tools.level(player.getUniqueId(), zone.realm(), tool, stat);
    }

    public UpgradeZone.Step next(Player player, UpgradeZone zone, String tool) {
        return zone.next(tool, stat -> own(player, zone, tool, stat));
    }

    // Behind while a zone played before this one still sells the tool something
    public UpgradeZone.Status status(Player player, UpgradeZone zone, String tool) {
        UpgradeZone.Status status = zone.status(tool, stat -> own(player, zone, tool, stat));
        return status == UpgradeZone.Status.OPEN && unfinished(player, zone, tool) != null ? UpgradeZone.Status.BEHIND : status;
    }

    // The first zone before this one with a step of the tool not bought yet, null when
    // there is none. A released zone never waits on one not out yet, players cannot buy
    // there. In a zone not out yet, which only admins reach, every zone before it counts
    public UpgradeZone unfinished(Player player, UpgradeZone zone, String tool) {
        boolean released = registry.getRegions().isZoneReleased(zone.id());
        for (String id : zone.before()) {
            UpgradeZone earlier = registry.getUpgradeZone(id);
            if (earlier == null || (released && !registry.getRegions().isZoneReleased(id))) continue;
            if (next(player, earlier, tool) != null) return earlier;
        }
        return null;
    }

    // Why a tool is behind, for the shop to say. Only behind while an earlier zone is
    // unfinished, so there is always one to name
    public String behindReason(Player player, UpgradeZone zone, ToolType tool) {
        UpgradeZone earlier = unfinished(player, zone, tool.id());
        return "Buy every " + tool.name() + " upgrade at " + (earlier == null ? "the zones before" : earlier.name()) + " first";
    }

    // How many steps of a tool's chain in a zone are bought
    public int bought(Player player, UpgradeZone zone, String tool) {
        int bought = 0;
        for (UpgradeZone.Step step : zone.chain(tool)) {
            if (own(player, zone, tool, step.stat()) >= step.level()) bought++;
        }
        return bought;
    }

    // Every upgrade the zone sells is bought
    public boolean maxed(Player player, String zoneId) {
        UpgradeZone zone = registry.getUpgradeZone(zoneId);
        if (zone == null || zone.tools().isEmpty()) return false;
        for (String tool : zone.tools()) {
            if (status(player, zone, tool) != UpgradeZone.Status.MAXED) return false;
        }
        return true;
    }

    // Every released zone is maxed, what the Overworld Core needs. The ones not out
    // yet cannot be bought
    public boolean maxedAll(Player player) {
        for (String zone : registry.getRegions().releasedZones()) {
            if (!maxed(player, zone)) return false;
        }
        return true;
    }

    // Every zone of a world is maxed. False for a world with no zones yet
    public boolean maxedRegion(Player player, String region) {
        List<String> zones = registry.getRegions().zonesOf(region);
        if (zones.isEmpty()) return false;
        for (String zone : zones) {
            if (!maxed(player, zone)) return false;
        }
        return true;
    }

    // "☘ Fortune +8", or "Iron Pickaxe" for a material. The number is what the tool
    // will have in all once the step is bought, not the level within the zone's
    // realm, since realms add up
    public Component describe(Player player, UpgradeZone zone, ToolType tool, UpgradeZone.Step step) {
        if (step.stat().equals(ToolLevels.MATERIAL) || step.stat().equals(ToolLevels.UNLOCK)) {
            String material = ToolLevels.material(tool.materials(), step.stat().equals(ToolLevels.UNLOCK) ? 0 : step.level());
            if (material.equalsIgnoreCase(ToolLevels.NO_MATERIAL)) return Component.text(tool.name());
            return Component.text(material.charAt(0) + material.substring(1).toLowerCase() + " " + tool.name());
        }
        Realm realm = tools.realmOf(player);
        int total = realm == null ? 0 : tools.effective(player.getUniqueId(), realm, tool.id()).getOrDefault(step.stat(), 0);
        int after = total - own(player, zone, tool.id(), step.stat()) + step.level();
        if (step.stat().equals(ToolType.LEVEL)) {
            // The stats the tool has once it is bought, "⛏ Efficiency +2.5 ☘ Fortune +1", never the level
            List<String> parts = new ArrayList<>();
            tool.perLevel().forEach((id, per) -> {
                StatData stat = registry.getStat(id);
                if (stat != null) parts.add(stat.line(per * after));
            });
            return TextUtils.parse(String.join(" ", parts));
        }
        StatData stat = registry.getStat(step.stat());
        return TextUtils.parse(stat == null ? step.stat() + " " + after : stat.line(after));
    }

    // "⛏ Efficiency 2 → 2.5 ☘ Fortune 0.8 → 1": what a tool level changes, as its stats
    // (tools.csv per_level). Players see the stat buffs, never the level itself
    private Component levelChange(ToolType tool, int now, int after) {
        List<String> parts = new ArrayList<>();
        tool.perLevel().forEach((id, per) -> {
            StatData stat = registry.getStat(id);
            if (stat != null) parts.add(stat.label() + " <gray>" + stat.format(per * now) + " <dark_gray>→ <"
                    + stat.colour() + "><b>" + stat.format(per * after) + "</b>");
        });
        return TextUtils.parse(String.join(" ", parts));
    }

    // What buying the step changes, before and after: "☘ Fortune 5 → 8", or
    // "Stone → Iron Pickaxe" for a material, "New: Shovel" for a first purchase
    public Component change(Player player, UpgradeZone zone, ToolType tool, UpgradeZone.Step step) {
        if (step.stat().equals(ToolLevels.UNLOCK)) {
            return TextUtils.parse("<good>New: <white>").append(describe(player, zone, tool, step));
        }
        Realm realm = tools.realmOf(player);
        int total = realm == null ? 0 : tools.effective(player.getUniqueId(), realm, tool.id()).getOrDefault(step.stat(), 0);
        if (step.stat().equals(ToolLevels.MATERIAL)) {
            String now = ToolLevels.material(tool.materials(), total);
            String name = now.equalsIgnoreCase(ToolLevels.NO_MATERIAL) ? "" : now.charAt(0) + now.substring(1).toLowerCase();
            return TextUtils.parse("<gray>" + name + " <dark_gray>→ <white>").append(describe(player, zone, tool, step));
        }
        int after = total - own(player, zone, tool.id(), step.stat()) + step.level();
        if (step.stat().equals(ToolType.LEVEL)) return levelChange(tool, total, after);
        StatData stat = registry.getStat(step.stat());
        if (stat == null) return TextUtils.parse("<white>" + step.stat() + " " + total + " → " + after);
        return TextUtils.parse(stat.label() + " <gray>" + stat.format(total) + " <dark_gray>→ <" + stat.colour() + "><b>" + stat.format(after));
    }

    // Why the player may not upgrade in a zone yet, its region's level or prestige; null when they may
    public String gate(Player player, UpgradeZone zone) {
        PlayerData data = plugin.getPlayerManager().get(player);
        if (data == null) return null;
        int needed = registry.getRegions().levelFor(zone.id());
        if (data.getLevel() < needed) return "You need level " + needed + " to upgrade here";
        int prestige = registry.getRegions().prestigeFor(zone.id());
        if (data.getPrestige() < prestige) return "You need prestige " + prestige + " to upgrade here";
        return null;
    }

    // What a step costs this player: its price grows x PRICE_GROWTH for every prestige
    // they have, so each run is harder than the last (prestige milestones make up for it)
    public List<MenuItem> costs(Player player, UpgradeZone.Step step) {
        PlayerData data = plugin.getPlayerManager().get(player);
        int prestige = data == null ? 0 : data.getPrestige();
        if (prestige <= 0) return step.costs();
        double scale = Math.pow(org.charky.aurora.features.player.Prestige.PRICE_GROWTH, prestige);
        List<MenuItem> scaled = new java.util.ArrayList<>();
        for (MenuItem cost : step.costs()) {
            MenuItem copy = cost.copy();
            copy.setAmount((int) Math.ceil(cost.getAmount() * scale));
            scaled.add(copy);
        }
        return scaled;
    }

    // Null if the next step of the tool's chain was bought, otherwise why not
    public String buy(Player player, UpgradeZone zone, String toolId) {
        ToolType tool = registry.getToolType(toolId);
        BackpackData backpack = backpackOf(player);
        if (tool == null || backpack == null) return "Not ready yet, try again in a moment";

        UpgradeZone.Step step = next(player, zone, toolId);
        if (step == null) return "That tool is maxed here";
        // Each region opens at a level and prestige, see regions.csv
        String gated = gate(player, zone);
        if (gated != null) return gated;
        if (status(player, zone, toolId) == UpgradeZone.Status.BEHIND) return behindReason(player, zone, tool);
        boolean unlock = step.stat().equals(ToolLevels.UNLOCK);
        if (!unlock && !tool.isSet() && !tools.owns(player.getUniqueId(), toolId)) return "You need to buy the " + tool.name() + " first";
        List<MenuItem> costs = costs(player, step);
        if (!backpack.hasItems(player, costs)) return "Not enough items";

        backpack.removeItems(player, costs);
        Component bought = describe(player, zone, tool, step);
        // Bought before it is handed over, so a full inventory never costs the tool
        if (unlock) tools.set(player.getUniqueId(), zone.realm(), toolId, ToolLevels.MATERIAL, 0);
        else tools.set(player.getUniqueId(), zone.realm(), toolId, step.stat(), step.level());
        if (!tool.isSet() && !tools.carries(player, tool) && !tools.give(player, tool)) {
            TextUtils.error(player, "Your inventory is full, click the trader again to take it.");
        }

        player.sendMessage(TextUtils.prefixed("<good><b>UPGRADED</b> <gray>" + tool.name() + " <dark_gray>» ").append(bought));
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.5f, 1.4f);
        Sounds.BUY.play(player);
        boolean zoneMaxed = maxed(player, zone.id());
        if (zoneMaxed) onMaxed.accept(player, zone.id(), registry.getRegions().of(zone.id()));
        onBought.accept(player, zone.id());
        onPurchase.accept(player, zone, step, zoneMaxed);
        return null;
    }

    // upgrades:<zone> opens a zone's main trader, upgrades:<zone>@<tool> the trader that
    // sells only that tool
    public void open(Player player, String target) {
        int at = target.indexOf('@');
        String zoneId = at < 0 ? target : target.substring(0, at);
        String only = at < 0 ? null : target.substring(at + 1).toLowerCase();
        UpgradeZone zone = registry.getUpgradeZone(zoneId);
        if (zone == null) {
            TextUtils.error(player, "There are no upgrades here yet.");
            return;
        }
        new UpgradeMenu(this, registry, zone, only).open(player);
        onOpened.accept(player, zoneId);
    }
}
