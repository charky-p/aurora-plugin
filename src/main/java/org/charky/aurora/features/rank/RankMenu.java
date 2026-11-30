package org.charky.aurora.features.rank;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;

import java.util.ArrayList;
import java.util.List;

// Every rank, /ranks, sorted into categories: playtime (with Member), purchasable,
// donor and staff. Click one you own to wear it. The ones you don't say how to get
// them: hours played, or the price in /shop. Staff ranks are for ops to see; anyone
// else sees only the staff ranks they have, and the Staff category only with one
public class RankMenu extends PagedMenu {
    // A category of the menu and the kinds of rank in it
    enum Category {
        PLAYTIME("<green><b>Playtime", Material.CLOCK, "Earned by playing", Rank.Kind.DEFAULT, Rank.Kind.PLAYTIME),
        PURCHASABLE("<gold><b>Purchasable", Material.GOLD_INGOT, "Bought with Essence", Rank.Kind.SHOP),
        DONOR("<light_purple><b>Donor", Material.DIAMOND, "From a donor package", Rank.Kind.DONOR),
        STAFF("<red><b>Staff", Material.SHIELD, "For the people who run the server", Rank.Kind.STAFF);

        final String title;
        final Material icon;
        final String note;
        final List<Rank.Kind> kinds;

        Category(String title, Material icon, String note, Rank.Kind... kinds) {
            this.title = title;
            this.icon = icon;
            this.note = note;
            this.kinds = List.of(kinds);
        }
    }

    private final RankManager ranks;
    // Null for the list of categories
    private final Category category;
    private List<Rank> all = List.of();
    private List<Category> shownCategories = List.of();

    public RankMenu(RankManager ranks, DataRegistry registry) {
        this(ranks, registry, null);
    }

    RankMenu(RankManager ranks, DataRegistry registry, Category category) {
        super(registry, category == null ? "Ranks" : "Ranks: " + net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(TextUtils.parse(category.title)));
        this.ranks = ranks;
        this.category = category;
    }

    // The ranks a player may see: staff ones only for ops or the ones they have, and
    // ranks not out yet only for admins or whoever has one
    private List<Rank> visible(Player player) {
        return Ranks.all().stream()
                .filter(rank -> rank.kind() != Rank.Kind.STAFF || player.isOp() || ranks.owns(player, rank))
                .filter(rank -> Ranks.isReleased(rank) || ranks.owns(player, rank) || player.hasPermission("aurora.admin"))
                .toList();
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        if (category == null) return categories(player);
        Rank worn = ranks.worn(player);
        all = visible(player).stream().filter(rank -> category.kinds.contains(rank.kind())).toList();
        List<ItemStack> items = new ArrayList<>();
        for (Rank rank : all) {
            boolean owned = ranks.owns(player, rank);
            ItemStack item = new ItemStack(owned ? Material.NAME_TAG : Material.GRAY_DYE);
            item.editMeta(meta -> {
                meta.displayName(TextUtils.parse("<!italic>").append(rank.component()));

                List<Component> lore = new ArrayList<>();
                lore.add(TextUtils.parse("<!italic><dark_gray>" + source(rank)));
                lore.add(Component.empty());
                if (rank == worn) lore.add(TextUtils.parse("<!italic><green>You are wearing this"));
                else if (owned) lore.add(TextUtils.parse("<!italic><action><b>CLICK</b> <gray>to wear"));
                else lore.add(TextUtils.parse("<!italic><red>" + locked(player, rank)));
                meta.lore(lore);

                if (rank == worn) meta.setEnchantmentGlintOverride(true);
            });
            items.add(item);
        }
        return items;
    }

    private static String source(Rank rank) {
        return switch (rank.kind()) {
            case DEFAULT -> "Everyone starts with this";
            case PLAYTIME -> "Earned by playing for " + hours(rank.requirement()) + "h";

            case SHOP -> "Bought for " + String.format("%,d", rank.requirement()) + " Essence, coming later";
            case DONOR -> "A donor rank";
            case STAFF -> "A staff rank";
        };
    }

    private String locked(Player player, Rank rank) {
        if (rank.kind() == Rank.Kind.SHOP) return "Coming later";
        if (rank.kind() != Rank.Kind.PLAYTIME) return "Locked";

        long left = rank.requirement() - ranks.playtimeOf(player);
        return "Play " + (left >= 3600 ? hours(left) + " more hours" : Math.max(1, left / 60) + " more minutes");
    }

    private static long hours(long seconds) {
        return seconds / 3600;
    }

    // One button a category that has anything to show
    private List<ItemStack> categories(Player player) {
        List<Rank> seen = visible(player);
        shownCategories = java.util.Arrays.stream(Category.values())
                .filter(each -> seen.stream().anyMatch(rank -> each.kinds.contains(rank.kind()))).toList();
        all = seen;
        List<ItemStack> items = new ArrayList<>();
        Rank worn = ranks.worn(player);
        for (Category each : shownCategories) {
            List<Rank> in = seen.stream().filter(rank -> each.kinds.contains(rank.kind())).toList();
            long owned = in.stream().filter(rank -> ranks.owns(player, rank)).count();
            boolean wearing = each.kinds.contains(worn.kind());
            items.add(button(each.icon, each.title, List.of("<gray>" + each.note, "",
                    "<gray>Unlocked: <white>" + owned + "/" + in.size(),
                    wearing ? "<green>You wear one of these" : "", "<action><b>CLICK</b> <gray>to open")));
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        long owned = all.stream().filter(rank -> ranks.owns(player, rank)).count();
        long played = ranks.playtimeOf(player);
        return List.of(
                TextUtils.parse("<!italic><gray>Wearing: ").append(ranks.worn(player).component()),
                TextUtils.parse("<!italic><gray>Unlocked: <white>" + owned + "/" + all.size()),
                TextUtils.parse("<!italic><gray>Played: <white>" + played / 3600 + "h " + played % 3600 / 60 + "m"));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (category == null) {
            if (index < shownCategories.size()) new RankMenu(ranks, registry, shownCategories.get(index)).open(player);
            return;
        }
        if (index >= all.size()) return;

        Rank rank = all.get(index);
        if (!ranks.owns(player, rank) || rank == ranks.worn(player)) return;

        String problem = ranks.wear(player, rank);
        if (problem != null) {
            TextUtils.error(player, problem);
            return;
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f);
        render(player);
    }

    @Override
    protected void back(Player player) {
        if (category != null) new RankMenu(ranks, registry).open(player);
        else super.back(player);
    }
}
