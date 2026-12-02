package org.charky.aurora.features.tool;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.loot.MenuItem;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.player.BackpackData;
import org.charky.aurora.features.tool.UpgradeZone.Status;
import org.charky.aurora.features.tool.UpgradeZone.Step;
import org.charky.aurora.features.trader.TraderItem;
import org.charky.aurora.features.trader.TraderMenu;
import org.charky.aurora.features.trader.TraderNode;
import org.charky.aurora.common.menu.CostLine;

import java.util.ArrayList;
import java.util.List;

// A zone's upgrades: one entry for every tool the zone improves, drawn as the
// player has it. Clicking a tool buys the next step of its chain, and a tool whose
// chain is finished here says so. After the tools, whatever the zone's trades menu
// sells (guis_shops.csv, <zone>_trades), like a boss key, bought the same way as in
// any shop
public class UpgradeMenu extends PagedMenu {
    private final UpgradeShop shop;
    private final ToolManager tools;
    private final UpgradeZone zone;
    private final List<ToolType> types = new ArrayList<>();
    private final List<TraderItem> trades = new ArrayList<>();

    // only is the one tool a trader of its own sells (upgrades:<zone>@<tool>); null for the
    // zone's main trader, which sells every tool but those split off to their own trader
    public UpgradeMenu(UpgradeShop shop, DataRegistry registry, UpgradeZone zone, String only) {
        super(registry, "<gold><b>" + zone.name() + (only == null ? "" : " <dark_gray>| <white>" + toolName(registry, only)));
        this.shop = shop;
        this.tools = shop.tools();
        this.zone = zone;
        for (String id : zone.tools()) {
            if (only != null ? !id.equals(only) : zone.split().contains(id)) continue;
            ToolType type = registry.getToolType(id);
            if (type != null) types.add(type);
        }
        // The trades (a boss key...) are the main trader's
        if (only != null) return;
        TraderMenu extra = registry.getGui(zone.id() + TRADES_SUFFIX);
        if (extra != null) {
            for (TraderNode node : extra.nodes()) {
                if (node instanceof TraderItem item) trades.add(item);
            }
        }
    }

    // The menu of things a zone's upgrades also sell
    public static final String TRADES_SUFFIX = "_trades";

    private static String toolName(DataRegistry registry, String id) {
        ToolType type = registry.getToolType(id);
        return type == null ? id : type.name();
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        BackpackData backpack = shop.backpackOf(player);
        List<ItemStack> items = new ArrayList<>();
        for (ToolType type : types) {
            Step next = shop.next(player, zone, type.id());
            Status status = shop.status(player, zone, type.id());
            // The Armour is levels every piece reads, never an item to own or carry
            boolean set = type.isSet();
            boolean owned = set || tools.owns(player.getUniqueId(), type.id());
            boolean carried = set || tools.carries(player, type);

            ItemStack item = tools.build(player, type);
            item.editMeta(meta -> {
                List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(TextUtils.parse("<!italic><gray>Upgrades here <white>" + shop.bought(player, zone, type.id())
                        + "<gray>/<white>" + zone.chain(type.id()).size()));
                String gated = shop.gate(player, zone);

                if (owned && !carried) {
                    lore.add(TextUtils.parse("<!italic>" + Style.action("to take it")));
                } else if (gated != null && status != Status.MAXED) {
                    lore.add(TextUtils.parse("<!italic><bad>" + gated));
                } else if (!owned && next != null && !next.stat().equals(ToolLevels.UNLOCK)) {
                    // Sold for the first time in another zone, never handed out here
                    lore.add(TextUtils.parse("<!italic><bad>You need to buy the " + type.name() + " first"));
                } else if (status == Status.MAXED) {
                    Component name = meta.displayName();
                    meta.displayName(TextUtils.parse("<!italic><good><b>✔ <sc>Maxed</sc></b> <dark_gray>| ")
                            .append(name == null ? Component.empty() : name));
                    lore.add(TextUtils.parse("<!italic><good>Nothing left to buy for it here."));
                    lore.add(TextUtils.parse("<!italic><gray>The next zone sells more."));
                } else if (status == Status.BEHIND) {
                    lore.add(TextUtils.parse("<!italic><bad>" + shop.behindReason(player, zone, type)));
                } else {
                    lore.add(TextUtils.parse("<!italic><gold><sc>Next</sc>"));
                    lore.add(TextUtils.parse("<!italic>  ").append(shop.change(player, zone, type, next)));
                    lore.add(Component.empty());
                    lore.add(TextUtils.parse("<!italic><gold><sc>Cost</sc>"));
                    boolean affordable = true;
                    for (MenuItem cost : shop.costs(player, next)) {
                        long have = backpack == null ? 0 : backpack.getAmount(player, cost.getId());
                        if (have < cost.getAmount()) affordable = false;
                        lore.add(CostLine.of(cost, have));
                    }
                    lore.add(Component.empty());
                    String click = next.stat().equals(ToolLevels.UNLOCK) ? "to buy it" : "to upgrade";
                    lore.add(TextUtils.parse(affordable ? "<!italic>" + Style.action(click) : "<!italic><bad>Not enough yet"));
                }
                meta.lore(lore);
            });
            // A finished tool is shown as an emerald block wearing the tool's name and
            // stats, so a maxed shop reads at a glance
            items.add(status == Status.MAXED && owned && carried ? item.withType(Material.EMERALD_BLOCK) : item);
        }
        for (TraderItem trade : trades) items.add(trade.getDisplayItem(player));
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        long maxed = types.stream().filter(type -> shop.status(player, zone, type.id()) == Status.MAXED).count();
        return List.of(
                TextUtils.parse("<!italic><gray>Maxed here <white>" + maxed + "<gray>/<white>" + types.size()));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index >= types.size()) {
            int trade = index - types.size();
            if (trade < trades.size()) trades.get(trade).onClick(player);
            render(player);
            return;
        }

        ToolType type = types.get(index);
        // A tool of theirs they do not carry is handed back, one they never had is bought
        if (!type.isSet() && tools.owns(player.getUniqueId(), type.id()) && !tools.carries(player, type)) {
            if (!tools.give(player, type)) TextUtils.error(player, "Your inventory is full.");
            render(player);
            return;
        }

        String problem = shop.buy(player, zone, type.id());
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }
}
