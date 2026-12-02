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

// Prestige: rare at first, then quicker. The first one needs level FIRST_LEVEL, the end of
// the Overworld (the Ironbound Quarry), and every one after needs LEVEL_STEP more, so a
// run always goes deeper than the last. Prestiging takes the level, XP, Coins, tool
// upgrades and backpack, and puts pets back to level 1 (kept, with their rarity); the
// wisp, Essence, cosmetics, ranks and prestige upgrades stay. It pays prestige tokens by
// how high the run got ((level / 50)^3, so pushing deeper pays far more), which buy
// upgrades kept for good, and free milestones by prestige count (Milestones). Zone
// upgrades cost PRICE_GROWTH more for every prestige, which the milestones make up for
public final class Prestige {
    public static final int FIRST_LEVEL = 300;
    public static final int LEVEL_STEP = 25;
    // Zone upgrade prices are multiplied by this for every prestige a player has
    public static final double PRICE_GROWTH = 1.25;
    // Start Level never starts a run closer than this to the level it needs
    public static final int START_GAP = 100;
    // Coins a block or kill pays for each XP it gives, before boosts
    // (0.034 when the Overworld ended at level 175; 0.0063 keeps its block Coins the same at 300)
    public static final double COINS_PER_XP = 0.0063;

    private Prestige() {
    }

    // "✦3" after a level, nothing before the first prestige
    public static String badge(int prestige) {
        return prestige > 0 ? " <accent>✦" + prestige : "";
    }

    // The level needed for the next prestige, for a player who has prestiged this often
    public static int required(int done) {
        return FIRST_LEVEL + LEVEL_STEP * done;
    }

    // Tokens a prestige at this level pays: 216 at 300, 274 at 325, 343 at 350, 512 at 400
    public static int tokensAt(int level) {
        return (int) Math.floor(Math.pow(level / 50.0, 3));
    }

    // The level a run starts at after this prestige: Start Level's levels, never closer
    // than START_GAP to what the next prestige needs
    static int startLevel(int prestige, double bought) {
        return (int) Math.max(0, Math.min(bought, required(prestige) - START_GAP));
    }

    // Null when done, otherwise why not
    static String prestige(Player player, DataRegistry registry, PlayerManager players, ToolManager tools,
                           PrestigeTokens tokens, Consumer<Player> resetOthers) {
        PlayerData data = players.get(player);
        if (data == null) return "Not ready yet, try again in a moment";
        int needed = required(data.getPrestige());
        if (data.getLevel() < needed) return "You need level " + needed + " to prestige";

        int paid = tokensAt(data.getLevel());
        int prestige = data.getPrestige() + 1;
        int start = startLevel(prestige, tokens.effect(player.getUniqueId(), PrestigeTokens.START_LEVELS));
        data.setPrestige(prestige);
        // Levels started with pay no Coins or Essence, they are just set
        data.setProgress(start, 0);
        data.setCoins(0);
        resetOthers.accept(player);
        tools.reset(player);
        headStart(player, registry, tools, tokens);
        tokens.add(player.getUniqueId(), paid);
        player.setLevel(start);
        player.setExp(0);
        player.showTitle(Title.title(TextUtils.parse("<gradient:#7F7FD5:#91EAE4><b>PRESTIGE " + prestige),
                TextUtils.parse("<white>+" + paid + " prestige tokens")));
        Sounds.RARE.play(player);
        for (Player online : Bukkit.getOnlinePlayers()) {
            TextUtils.send(online, "<accent><b>" + player.getName() + "</b> <gray>reached <gradient:#7F7FD5:#91EAE4><b>Prestige " + prestige + "</b></gradient><gray>!");
        }
        Milestones.Milestone reached = Milestones.at(prestige);
        if (reached != null) {
            TextUtils.send(player, "<gradient:#7F7FD5:#91EAE4><b>MILESTONE!</b></gradient> <white>" + String.join("<gray>, <white>", reached.rewards()));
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
            PlayerData data = players.get(player);
            int done = data == null ? 0 : data.getPrestige();
            int level = data == null ? 0 : data.getLevel();
            int start = startLevel(done + 1, tokens.effect(player.getUniqueId(), PrestigeTokens.START_LEVELS));
            List<String> milestones = new ArrayList<>();
            for (Milestones.Milestone milestone : Milestones.ALL) {
                String colour = milestone.prestige() <= done ? "<good>" : milestone.prestige() == done + 1 ? "<white>" : "<dark_gray>";
                milestones.add(colour + "✦" + milestone.prestige() + " <gray>" + String.join(", ", milestone.rewards()));
            }
            milestones.add("");
            milestones.add("<dark_gray>Free on prestiging, yours for good");
            return List.of(
                    button(Material.BARRIER, "<bad><b>You lose", List.of("<gray>Your level and XP", "<gray>Your Coins",
                            "<gray>Your tool upgrades", "<gray>What is in your backpack")),
                    button(Material.CHEST, "<good><b>You keep", List.of("<gray>Your pets (back to level 1)", "<gray>Your wisp upgrades",
                            "<gray>Your prestige upgrades", "<gray>Your Essence", "<gray>Cosmetics and ranks", "<gray>Collections")),
                    button(Material.NETHER_STAR, "<gradient:#7F7FD5:#91EAE4><b>You get", List.of(
                            "<accent>+" + tokensAt(Math.max(level, required(done))) + " prestige tokens",
                            "<dark_gray>(more the higher your level: (level/50)³)",
                            "<gray>Your next run starts at level <white>" + start,
                            "<gray>Zone upgrades then cost <white>x" + String.format("%.2f", Math.pow(PRICE_GROWTH, done + 1)),
                            "<gray>The prestige after needs level <white>" + required(done + 1))),
                    button(Material.BEACON, "<gradient:#7F7FD5:#91EAE4><b>Milestones", milestones));
        }

        @Override
        protected List<Component> info(Player player, List<ItemStack> entries) {
            PlayerData data = players.get(player);
            return lore(List.of("<gray>Prestige <white>" + (data == null ? 0 : data.getPrestige()),
                    "<gray>Tokens <accent>" + tokens.tokens(player.getUniqueId()),
                    "<gray>Needs level <white>" + required(data == null ? 0 : data.getPrestige())));
        }

        @Override
        protected void decorate(Player player, org.bukkit.inventory.Inventory inventory) {
            PlayerData data = players.get(player);
            int needed = required(data == null ? 0 : data.getPrestige());
            boolean ready = data != null && data.getLevel() >= needed;
            inventory.setItem(CONFIRM_SLOT, button(ready ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
                    ready ? "<good><b>Prestige now" : "<gray><b>Prestige", ready
                            ? List.of("<gray>Starts the main line again.", "", Style.action("to prestige"))
                            : List.of("<bad>Needs level " + needed)));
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
            String problem = prestige(player, registry, players, tools, tokens, resetOthers);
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
                case PrestigeTokens.START_LEVELS -> "start runs at level " + number;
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
