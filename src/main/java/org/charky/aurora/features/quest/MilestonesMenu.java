package org.charky.aurora.features.quest;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.models.QuestMilestoneModel;
import org.charky.aurora.features.cosmetic.Cosmetic;
import org.charky.aurora.features.cosmetic.Cosmetics;

import java.util.ArrayList;
import java.util.List;

// Lifetime milestones (quest_milestones.csv): one item a line, its tiers in the lore,
// the next one with how far along. Paid into the Reward Cart as each is reached
public class MilestonesMenu extends PagedMenu {
    private static final int CART_SLOT = 52;

    private final Quests quests;
    private final QuestsMenu parent;

    public MilestonesMenu(DataRegistry registry, Quests quests, QuestsMenu parent) {
        super(registry, "<gradient:#7F7FD5:#91EAE4><b>Milestones");
        this.quests = quests;
        this.parent = parent;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        List<ItemStack> entries = new ArrayList<>();
        for (String line : Quests.LINES) {
            List<QuestMilestoneModel> tiers = quests.tiers(line);
            if (tiers.isEmpty()) continue;
            long count = quests.lifetimeCount(player, line);
            int paid = quests.tierPaid(player, line);
            List<String> lore = new ArrayList<>();
            lore.add("<gray>So far <white>" + (line.equals("playtime") ? Quests.timeText(count) : String.format("%,d", count)));
            lore.add("");
            QuestMilestoneModel next = null;
            for (QuestMilestoneModel tier : tiers) {
                boolean done = tier.tier <= paid;
                if (!done && next == null) next = tier;
                StringBuilder row = new StringBuilder(done ? "<good>✔ " : "<dark_gray>✘ ");
                row.append(done ? "<white>" : "<gray>").append(Quests.roman(tier.tier)).append(" <gray>")
                        .append(Quests.goalText(line, tier.target)).append(" <aqua>").append(tier.essence).append(" Essence");
                Cosmetic cosmetic = tier.cosmetic == null || tier.cosmetic.isBlank() ? null : Cosmetics.get(tier.cosmetic);
                if (cosmetic != null) row.append(" <gray>+ ").append(cosmetic.display());
                lore.add(row.toString());
            }
            if (next != null) {
                lore.add("");
                lore.add("<gray>Next " + QuestsMenu.bar(count, next.target) + " <gray>"
                        + Math.min(100, count * 100 / Math.max(1, next.target)) + "%");
            }
            entries.add(button(icon(line), "<gradient:#7F7FD5:#91EAE4><b>" + Quests.lineName(line), lore, next == null));
        }
        return entries;
    }

    private static Material icon(String line) {
        return switch (line) {
            case "blocks" -> Material.GOLDEN_PICKAXE;
            case "mobs" -> Material.GOLDEN_SWORD;
            case "playtime" -> Material.CLOCK;
            case "dailies" -> Material.WRITABLE_BOOK;
            default -> Material.PAPER;
        };
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return lore(List.of("<gray>Counted for life. Each tier pays", "<gray>into your Reward Cart.", ""));
    }

    @Override
    protected void decorate(Player player, Inventory inventory) {
        inventory.setItem(CART_SLOT, RewardCartMenu.cartButton(quests.cart(player).size()));
    }

    @Override
    protected void onButtonClick(Player player, int slot) {
        if (slot == CART_SLOT) new RewardCartMenu(registry, quests, parent).open(player);
    }

    @Override
    protected void back(Player player) {
        parent.open(player);
    }
}
