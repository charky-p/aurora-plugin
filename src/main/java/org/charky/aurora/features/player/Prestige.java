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
import org.charky.aurora.features.tool.ToolManager;

import java.util.List;
import java.util.function.Consumer;

// Prestige: once a player reaches LEVEL (the end of the Overworld and the Caverns) they
// may start the main line again. Their level, XP, Coins, tool upgrades and backpack go,
// and their pets go back to level 1 (kept, with their rarity); the wisp, Essence,
// cosmetics and ranks stay. Each prestige pays more Coins and XP
// for good, and opens the next world at the end of the line (regions.csv prestige)
public final class Prestige {
    public static final int LEVEL = 350;
    // Coins a block or kill pays for each XP it gives, before boosts. Set so a first run
    // of the Overworld still pays about 47,500 Coins with the block XP of xp_pace.py
    public static final double COINS_PER_XP = 0.034;
    static final double COINS_PER_PRESTIGE = 0.10;
    static final double XP_PER_PRESTIGE = 0.05;

    private Prestige() {
    }

    // What a prestige count multiplies Coins and XP by, 1 with none
    public static double coinMultiplier(int prestige) {
        return 1 + COINS_PER_PRESTIGE * Math.max(0, prestige);
    }

    public static double xpMultiplier(int prestige) {
        return 1 + XP_PER_PRESTIGE * Math.max(0, prestige);
    }

    // "✦3" after a level, nothing before the first prestige
    public static String badge(int prestige) {
        return prestige > 0 ? " <accent>✦" + prestige : "";
    }

    // Null when done, otherwise why not
    static String prestige(Player player, PlayerManager players, ToolManager tools, Consumer<Player> resetOthers) {
        PlayerData data = players.get(player);
        if (data == null) return "Not ready yet, try again in a moment";
        if (data.getLevel() < LEVEL) return "You need level " + LEVEL + " to prestige";

        int prestige = data.getPrestige() + 1;
        data.setPrestige(prestige);
        data.setProgress(0, 0);
        data.setCoins(0);
        resetOthers.accept(player);
        tools.reset(player);
        player.setLevel(0);
        player.setExp(0);
        player.showTitle(Title.title(TextUtils.parse("<gradient:#7F7FD5:#91EAE4><b>PRESTIGE " + prestige),
                TextUtils.parse("<white>+" + Math.round(COINS_PER_PRESTIGE * 100) + "% Coins, +" + Math.round(XP_PER_PRESTIGE * 100) + "% XP for good")));
        Sounds.RARE.play(player);
        for (Player online : Bukkit.getOnlinePlayers()) {
            TextUtils.send(online, "<accent><b>" + player.getName() + "</b> <gray>reached <gradient:#7F7FD5:#91EAE4><b>Prestige " + prestige + "</b></gradient><gray>!");
        }
        return null;
    }

    // /a -> Prestige: what goes, what stays and what it gives, then one button to do it
    public static class Menu extends PagedMenu {
        private static final int CONFIRM_SLOT = 49;

        private final PlayerManager players;
        private final ToolManager tools;
        private final Consumer<Player> resetOthers;

        public Menu(DataRegistry registry, PlayerManager players, ToolManager tools, Consumer<Player> resetOthers) {
            super(registry, "<gradient:#7F7FD5:#91EAE4><b>Prestige");
            this.players = players;
            this.tools = tools;
            this.resetOthers = resetOthers;
        }

        @Override
        protected List<ItemStack> entries(Player player) {
            PlayerData data = players.get(player);
            int next = (data == null ? 0 : data.getPrestige()) + 1;
            return List.of(
                    button(Material.BARRIER, "<bad><b>You lose", List.of("<gray>Your level and XP", "<gray>Your Coins",
                            "<gray>Your tool upgrades", "<gray>What is in your backpack")),
                    button(Material.CHEST, "<good><b>You keep", List.of("<gray>Your pets (back to level 1)", "<gray>Your wisp upgrades", "<gray>Your Essence",
                            "<gray>Cosmetics and ranks", "<gray>Collections")),
                    button(Material.NETHER_STAR, "<gradient:#7F7FD5:#91EAE4><b>You get", List.of(
                            "<#FFD84D>+" + Math.round(COINS_PER_PRESTIGE * 100 * next) + "% Coins <gray>for good",
                            "<#B8F26B>+" + Math.round(XP_PER_PRESTIGE * 100 * next) + "% XP <gray>for good",
                            "<gray>The next world opens at the end of the line")));
        }

        @Override
        protected List<Component> info(Player player, List<ItemStack> entries) {
            PlayerData data = players.get(player);
            return lore(List.of("<gray>Prestige <white>" + (data == null ? 0 : data.getPrestige()),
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
        }

        @Override
        protected void onButtonClick(Player player, int slot) {
            if (slot != CONFIRM_SLOT) return;
            String problem = prestige(player, players, tools, resetOthers);
            if (problem != null) {
                TextUtils.error(player, problem);
                return;
            }
            player.closeInventory();
        }
    }
}
