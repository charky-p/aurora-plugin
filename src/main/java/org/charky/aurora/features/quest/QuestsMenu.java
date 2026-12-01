package org.charky.aurora.features.quest;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.models.QuestDailyModel;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// /quests and /a Quests: today's five dailies and the bonus for all of them. Clicking an
// unfinished one twice rerolls it (one free a day), a click each so Bedrock works too.
// Buttons lead to the milestones and the Reward Cart
public class QuestsMenu extends PagedMenu {
    private static final int MILESTONES_SLOT = 46;
    private static final int CART_SLOT = 52;

    private final Quests quests;
    // The slot clicked once, waiting for the second click that rerolls it
    private String armed;

    public QuestsMenu(DataRegistry registry, Quests quests) {
        super(registry, "<gold><b>Quests");
        this.quests = quests;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        Map<String, Daily> dailies = quests.dailies(player);
        List<ItemStack> entries = new ArrayList<>();
        for (Daily daily : dailies.values()) {
            QuestDailyModel slot = quests.slotModel(daily.slot);
            List<String> lore = new ArrayList<>();
            lore.add("<white>" + quests.describe(daily));
            lore.add(bar(daily.progress(), daily.goal) + " <gray>" + amount(daily, daily.progress()) + "/" + amount(daily, daily.goal));
            lore.add("");
            lore.add("<gray>Pays " + Quests.payText(new CartReward("", 0, "", daily.coins, daily.essence, null, null)));
            if (slot != null) lore.add("<dark_gray>About " + Quests.timeText(slot.minutes));
            lore.add("");
            if (daily.done()) {
                lore.add("<good><b>DONE</b> <gray>- the reward is in the Reward Cart");
            } else if (daily.slot.equals(armed)) {
                lore.add("<bad><b>CLICK AGAIN</b> <gray>to reroll it");
            } else if (quests.rerollsLeft(player) > 0) {
                lore.add(Style.action("twice to reroll it <dark_gray>(" + quests.rerollsLeft(player) + " free today)"));
            } else {
                lore.add("<dark_gray>No rerolls left today");
            }
            String name = (daily.done() ? "<good><b>" : "<gold><b>") + (slot == null ? daily.slot : slot.name);
            entries.add(button(icon(daily), name, lore, daily.done()));
        }
        QuestDailyModel bonus = quests.bonus();
        if (bonus != null && !dailies.isEmpty()) {
            long done = dailies.values().stream().filter(Daily::done).count();
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Finish all " + dailies.size() + " dailies today");
            lore.add(bar(done, dailies.size()) + " <gray>" + done + "/" + dailies.size());
            lore.add("");
            lore.add("<gray>Pays <#FFE14D>one of: <white>" + String.join("<gray>, <white>",
                    bonus.boosters.stream().map(quests::boosterName).toList()));
            lore.add("");
            lore.add(quests.bonusPaid(player) ? "<good><b>DONE</b> <gray>- the reward is in the Reward Cart" : "<dark_gray>Paid when the last one is done");
            entries.add(button(Material.NETHER_STAR, "<gradient:#F7971E:#FFD200><b>" + bonus.name, lore, quests.bonusPaid(player)));
        }
        return entries;
    }

    private static String amount(Daily daily, int value) {
        return daily.kind.equals("playtime") ? value + "m" : String.format("%,d", value);
    }

    private static Material icon(Daily daily) {
        return switch (daily.kind) {
            case "blocks" -> Material.IRON_PICKAXE;
            case "one_block" -> Material.DIAMOND_PICKAXE;
            case "mobs" -> Material.IRON_SWORD;
            case "one_mob" -> Material.DIAMOND_SWORD;
            case "playtime" -> Material.CLOCK;
            default -> Material.PAPER;
        };
    }

    // Twenty bars, green as far as it has got
    static String bar(long progress, long goal) {
        int filled = goal <= 0 ? 0 : (int) Math.min(20, progress * 20 / goal);
        return "<green>" + "|".repeat(filled) + "<dark_gray>" + "|".repeat(20 - filled);
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        Duration left = Quests.untilReset();
        return lore(List.of(
                "<gray>Five dailies a day, from a few",
                "<gray>minutes up to about two hours.",
                "",
                "<gray>New ones in <white>" + left.toHours() + "h " + left.toMinutesPart() + "m",
                "<gray>Free rerolls left <white>" + quests.rerollsLeft(player),
                ""));
    }

    @Override
    protected void decorate(Player player, Inventory inventory) {
        inventory.setItem(MILESTONES_SLOT, button(Material.EXPERIENCE_BOTTLE, "<gradient:#7F7FD5:#91EAE4><b>Milestones", List.of(
                "<gray>Lifetime goals for blocks, mobs,", "<gray>playtime and dailies done.", "", Style.action("to open"))));
        inventory.setItem(CART_SLOT, RewardCartMenu.cartButton(quests.cart(player).size()));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        List<String> slots = new ArrayList<>(quests.dailies(player).keySet());
        if (index < 0 || index >= slots.size()) return;
        String slot = slots.get(index);
        Daily daily = quests.dailies(player).get(slot);
        if (daily == null || daily.done()) return;
        if (!slot.equals(armed)) {
            if (quests.rerollsLeft(player) <= 0) {
                TextUtils.error(player, "No rerolls left today, they come back at midnight");
                return;
            }
            armed = slot;
            Sounds.CLICK.play(player);
            render(player);
            return;
        }
        armed = null;
        String problem = quests.reroll(player, slot);
        if (problem != null) TextUtils.error(player, problem);
        else Sounds.SUCCESS.play(player);
        render(player);
    }

    @Override
    protected void onButtonClick(Player player, int slot) {
        if (slot == MILESTONES_SLOT) new MilestonesMenu(registry, quests, this).open(player);
        else if (slot == CART_SLOT) new RewardCartMenu(registry, quests, this).open(player);
    }
}
