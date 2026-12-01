package org.charky.aurora.features.quest;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.cosmetic.Cosmetic;
import org.charky.aurora.features.cosmetic.Cosmetics;

import java.util.ArrayList;
import java.util.List;

// The Reward Cart: every quest and milestone reward not collected yet, oldest first.
// Opened from the chest minecart trader (reward_cart in traders.csv), /quests and /a
public class RewardCartMenu extends PagedMenu {
    private static final int COLLECT_ALL_SLOT = 52;

    private final Quests quests;
    // Where Back leads: the Quests menu, or the Aurora menu when opened from the cart itself
    private final QuestsMenu parent;

    public RewardCartMenu(DataRegistry registry, Quests quests, QuestsMenu parent) {
        super(registry, "<gold><b>Reward Cart");
        this.quests = quests;
        this.parent = parent;
    }

    // The cart's button in the other quest menus, with how many rewards wait in it
    static ItemStack cartButton(int waiting) {
        List<String> lore = new ArrayList<>();
        lore.add(waiting == 0 ? "<gray>Nothing to collect right now." : "<white>" + waiting + " <gray>reward" + (waiting == 1 ? "" : "s") + " to collect.");
        lore.add("");
        lore.add(Style.action("to open"));
        ItemStack item = button(Material.CHEST_MINECART, "<gold><b>Reward Cart", lore, waiting > 0);
        item.setAmount(Math.clamp(waiting, 1, 64));
        return item;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        List<ItemStack> entries = new ArrayList<>();
        for (CartReward reward : quests.cart(player)) {
            List<String> lore = new ArrayList<>();
            if (reward.coins() > 0) lore.add("<#FFD84D>⛃ <white>" + Style.coins(reward.coins()) + " Coins");
            if (reward.essence() > 0) lore.add("<aqua>✦ <white>" + reward.essence() + " Essence");
            if (reward.booster() != null) lore.add("<#FFE14D>⚡ <white>" + quests.boosterName(reward.booster()));
            if (reward.cosmetic() != null) {
                Cosmetic cosmetic = Cosmetics.get(reward.cosmetic());
                lore.add("<light_purple>★ <white>" + (cosmetic == null ? reward.cosmetic() : cosmetic.display()) + " <gray>suffix");
            }
            lore.add("");
            lore.add(Style.action("to collect"));
            entries.add(button(icon(reward), "<gold><b>" + reward.title(), lore));
        }
        return entries;
    }

    private static Material icon(CartReward reward) {
        if (reward.cosmetic() != null) return Material.NAME_TAG;
        if (reward.booster() != null) return Material.EXPERIENCE_BOTTLE;
        if (reward.title().startsWith("Milestone")) return Material.PRISMARINE_CRYSTALS;
        return Material.SUNFLOWER;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return lore(List.of("<gray>Quest and milestone rewards", "<gray>wait here until you collect them.", ""));
    }

    @Override
    protected void decorate(Player player, Inventory inventory) {
        int waiting = quests.cart(player).size();
        if (waiting == 0) return;
        inventory.setItem(COLLECT_ALL_SLOT, button(Material.HOPPER, "<good><b>Collect All", List.of(
                "<gray>Every reward here at once.", "", Style.action("to collect " + waiting)), true));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        List<CartReward> cart = quests.cart(player);
        if (index < 0 || index >= cart.size()) return;
        if (quests.collect(player, cart.get(index).id())) Sounds.BUY.play(player);
        render(player);
    }

    @Override
    protected void onButtonClick(Player player, int slot) {
        if (slot != COLLECT_ALL_SLOT) return;
        if (quests.collectAll(player) > 0) Sounds.SUCCESS.play(player);
        render(player);
    }

    @Override
    protected void back(Player player) {
        if (parent != null) parent.open(player);
        else super.back(player);
    }
}
