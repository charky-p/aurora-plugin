package org.charky.aurora.features.player;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.models.PrestigeUpgradeModel;
import org.charky.aurora.features.tool.ToolManager;
import org.charky.aurora.features.tool.ToolType;
import org.charky.aurora.features.tool.UpgradeShop;
import org.charky.aurora.features.tool.UpgradeZone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

// Prestige: quick and repeatable. From LEVEL (the end of Origin Isles) a player may
// start the main line again. Their level, XP, Coins, tool upgrades and backpack go, and
// their pets go back to level 1 (kept, with their rarity); the wisp, Essence, cosmetics,
// ranks and prestige upgrades stay. It pays prestige tokens for every zone the run
// maxed (PrestigeTokens.tokensFor its place in its world), which buy upgrades kept for
// good, and each prestige opens more regions (regions.csv prestige: Verdant at 1, the
// Marsh at 2, the Peaks at 4, the Quarry at 6), about one or two prestiges a region
public final class Prestige {
    public static final int LEVEL = 35;
    // Coins a block or kill pays for each XP it gives, before boosts. Set so a first run
    // of the Overworld still pays about 47,500 Coins with the block XP of xp_pace.py
    public static final double COINS_PER_XP = 0.034;

    private Prestige() {
    }

    // "✦3" after a level, nothing before the first prestige
    public static String badge(int prestige) {
        return prestige > 0 ? " <accent>✦" + prestige : "";
    }

    // Tokens prestiging now would pay: every released zone this run maxed
    static int earned(Player player, DataRegistry registry, UpgradeShop shop) {
        int total = 0;
        for (String id : registry.getRegions().releasedZones()) {
            UpgradeZone zone = registry.getUpgradeZone(id);
            if (zone != null && shop.maxed(player, id)) total += PrestigeTokens.tokensFor(zone.place());
        }
        return total;
    }

    // Null when done, otherwise why not
    static String prestige(Player player, DataRegistry registry, PlayerManager players, ToolManager tools,
                           UpgradeShop shop, PrestigeTokens tokens, Consumer<Player> resetOthers) {
        PlayerData data = players.get(player);
        if (data == null) return "Not ready yet, try again in a moment";
        if (data.getLevel() < LEVEL) return "You need level " + LEVEL + " to prestige";

        int paid = earned(player, registry, shop);
        int prestige = data.getPrestige() + 1;
        data.setPrestige(prestige);
        data.setProgress(0, 0);
        data.setCoins(0);
        resetOthers.accept(player);
        tools.reset(player);
        headStart(player, registry, tools, tokens);
        tokens.add(player.getUniqueId(), paid);
        player.setLevel(0);
        player.setExp(0);
        player.showTitle(Title.title(TextUtils.parse("<gradient:#7F7FD5:#91EAE4><b>PRESTIGE " + prestige),
                TextUtils.parse("<white>+" + paid + " prestige tokens")));
        Sounds.RARE.play(player);
        for (Player online : Bukkit.getOnlinePlayers()) {
            TextUtils.send(online, "<accent><b>" + player.getName() + "</b> <gray>reached <gradient:#7F7FD5:#91EAE4><b>Prestige " + prestige + "</b></gradient><gray>!");
        }
        return null;
    }

    // Head Start: the run begins with the pick this many levels up in the first zone's
    // region, never past what that region sells, so those shop steps are already bought
    static void headStart(Player player, DataRegistry registry, ToolManager tools, PrestigeTokens tokens) {
        int levels = (int) tokens.effect(player.getUniqueId(), PrestigeTokens.PICK_LEVELS);
        List<String> zones = registry.getUpgradeZoneIds();
        if (levels <= 0 || zones.isEmpty()) return;
        String realm = registry.getUpgradeZone(zones.getFirst()).realm();
        int sold = 0;
        for (String id : zones) {
            UpgradeZone zone = registry.getUpgradeZone(id);
            if (!zone.realm().equals(realm)) continue;
            for (UpgradeZone.Step step : zone.chain("pick")) {
                if (step.stat().equals(ToolType.LEVEL)) sold = Math.max(sold, step.level());
            }
        }
        if (sold > 0) tools.set(player.getUniqueId(), realm, "pick", ToolType.LEVEL, Math.min(levels, sold));
    }

    // /a -> Prestige: what goes, what stays and what it gives, the prestige upgrades,
    // then one button to do it
    public static class Menu extends PagedMenu {
        private static final int CONFIRM_SLOT = 49;
        private static final int UPGRADES_SLOT = 52;

        private final PlayerManager players;
        private final ToolManager tools;
        private final UpgradeShop shop;
        private final PrestigeTokens tokens;
        private final Consumer<Player> resetOthers;

        public Menu(DataRegistry registry, PlayerManager players, ToolManager tools, UpgradeShop shop, PrestigeTokens tokens,
                    Consumer<Player> resetOthers) {
            super(registry, "<gradient:#7F7FD5:#91EAE4><b>Prestige");
            this.players = players;
            this.tools = tools;
            this.shop = shop;
            this.tokens = tokens;
            this.resetOthers = resetOthers;
        }

        @Override
        protected List<ItemStack> entries(Player player) {
            return List.of(
                    button(Material.BARRIER, "<bad><b>You lose", List.of("<gray>Your level and XP", "<gray>Your Coins",
                            "<gray>Your tool upgrades", "<gray>What is in your backpack")),
                    button(Material.CHEST, "<good><b>You keep", List.of("<gray>Your pets (back to level 1)", "<gray>Your wisp upgrades",
                            "<gray>Your prestige upgrades", "<gray>Your Essence", "<gray>Cosmetics and ranks", "<gray>Collections")),
                    button(Material.NETHER_STAR, "<gradient:#7F7FD5:#91EAE4><b>You get", List.of(
                            "<accent>+" + earned(player, registry, shop) + " prestige tokens",
                            "<dark_gray>(for every zone you maxed this run)",
                            "<gray>More regions open with each prestige")));
        }

        @Override
        protected List<Component> info(Player player, List<ItemStack> entries) {
            PlayerData data = players.get(player);
            return lore(List.of("<gray>Prestige <white>" + (data == null ? 0 : data.getPrestige()),
                    "<gray>Tokens <accent>" + tokens.tokens(player.getUniqueId()),
                    "<gray>Opens at level <white>" + LEVEL));
        }

        @Override
        protected void decorate(Player player, org.bukkit.inventory.Inventory inventory) {
            PlayerData data = players.get(player);
            boolean ready = data != null && data.getLevel() >= LEVEL;
            inventory.setItem(CONFIRM_SLOT, button(ready ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
                    ready ? "<good><b>Prestige now" : "<gray><b>Prestige", ready
                            ? List.of("<gray>Starts the main line again.", "", Style.action("to prestige"))
                            : List.of("<bad>Needs level " + LEVEL)));
            inventory.setItem(UPGRADES_SLOT, button(Material.BEACON, "<accent><b>Prestige Upgrades", List.of(
                    "<gray>Spend prestige tokens on", "<gray>upgrades kept for good.",
                    "<gray>Tokens <accent>" + tokens.tokens(player.getUniqueId()), "", Style.action("to open"))));
        }

        @Override
        protected void onButtonClick(Player player, int slot) {
            if (slot == UPGRADES_SLOT) {
                new UpgradesMenu(registry, tokens, this).open(player);
                return;
            }
            if (slot != CONFIRM_SLOT) return;
            String problem = prestige(player, registry, players, tools, shop, tokens, resetOthers);
            if (problem != null) {
                TextUtils.error(player, problem);
                return;
            }
            player.closeInventory();
        }
    }

    // Prestige -> Prestige Upgrades: each one with its level, what it does and the next
    // level's price in tokens. Back leads to the prestige menu
    public static class UpgradesMenu extends PagedMenu {
        private final PrestigeTokens tokens;
        private final Menu back;

        UpgradesMenu(DataRegistry registry, PrestigeTokens tokens, Menu back) {
            super(registry, "<accent><b>Prestige Upgrades");
            this.tokens = tokens;
            this.back = back;
        }

        private List<Map.Entry<String, PrestigeUpgradeModel>> upgrades() {
            return new ArrayList<>(registry.getPrestigeUpgrades().entrySet());
        }

        @Override
        protected List<ItemStack> entries(Player player) {
            List<ItemStack> entries = new ArrayList<>();
            for (Map.Entry<String, PrestigeUpgradeModel> entry : upgrades()) {
                PrestigeUpgradeModel upgrade = entry.getValue();
                int level = tokens.level(player.getUniqueId(), entry.getKey());
                List<String> lore = new ArrayList<>();
                lore.add("<gray>" + upgrade.description);
                lore.add("");
                lore.add("<gray>Level <white>" + level + "<gray>/<white>" + upgrade.max);
                lore.add("<gray>Now <white>" + effect(upgrade, level));
                if (level >= upgrade.max) {
                    lore.add("<good>Maxed");
                } else {
                    lore.add("<gray>Next <white>" + effect(upgrade, level + 1));
                    lore.add("");
                    int cost = upgrade.cost(level);
                    lore.add("<gray>Cost <accent>" + cost + " tokens");
                    lore.add("");
                    lore.add(tokens.tokens(player.getUniqueId()) >= cost ? Style.action("to buy") : "<bad>Not enough tokens");
                }
                entries.add(button(material(upgrade.icon, Material.NETHER_STAR), "<accent><b>" + upgrade.name, lore, level > 0));
            }
            return entries;
        }

        private static String effect(PrestigeUpgradeModel upgrade, int level) {
            double value = upgrade.per_level * level;
            String number = value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
            return switch (upgrade.effect) {
                case PrestigeTokens.PICK_LEVELS -> "+" + number + " pick levels";
                case PrestigeTokens.XP_COINS -> "+" + number + "% XP and Coins";
                case PrestigeTokens.PET_XP -> "+" + number + "% pet XP";
                default -> "+" + number;
            };
        }

        @Override
        protected List<Component> info(Player player, List<ItemStack> entries) {
            return lore(List.of("<gray>Tokens <accent>" + tokens.tokens(player.getUniqueId()),
                    "<dark_gray>Earned by prestiging"));
        }

        @Override
        protected void onEntryClick(Player player, int index) {
            List<Map.Entry<String, PrestigeUpgradeModel>> list = upgrades();
            if (index < 0 || index >= list.size()) return;
            String problem = tokens.buy(player, list.get(index).getKey());
            if (problem != null) TextUtils.error(player, problem);
            render(player);
        }

        @Override
        protected void back(Player player) {
            back.open(player);
        }
    }
}
