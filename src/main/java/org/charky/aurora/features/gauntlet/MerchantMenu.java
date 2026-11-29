package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Ware;
import org.charky.aurora.features.gauntlet.GauntletRun.Member;

import java.util.ArrayList;
import java.util.List;

// The wandering merchant's offers after a boss floor, bought with the run's Shards,
// and Walk On to leave. The next floor starts once everyone has walked on
public class MerchantMenu extends PagedMenu {
    private final GauntletRuns runs;
    private final GauntletMerchant merchant;
    private List<Ware> shown = List.of();

    MerchantMenu(GauntletManager manager, GauntletRuns runs, GauntletMerchant merchant) {
        super(manager.registry(), "The Merchant");
        this.runs = runs;
        this.merchant = merchant;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        GauntletRun run = runs.runOf(player);
        Member member = runs.memberOf(player);
        List<ItemStack> items = new ArrayList<>();
        if (run == null || member == null) return items;
        shown = merchant.wares(member);
        int allowance = merchant.allowance(run, member);
        for (Ware ware : shown) {
            Material icon = Material.matchMaterial(ware.icon());
            ItemStack item = new ItemStack(icon == null || !icon.isItem() ? Material.CHEST : icon);
            boolean bought = member.bought.contains(ware.id());
            int price = merchant.price(run, ware, player);
            item.editMeta(meta -> {
                meta.displayName(TextUtils.parse("<!italic><b>" + merchant.title(member, ware)));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtils.parse("<!italic><gray>" + merchant.describe(member, ware)));
                lore.add(Component.empty());
                if (bought) {
                    lore.add(TextUtils.parse("<!italic><green>Bought"));
                } else {
                    lore.add(TextUtils.parse("<!italic><gray>Price: <aqua>" + price + " Shards"));
                    lore.add(TextUtils.parse(allowance >= price ? "<!italic><yellow>Click to buy" : "<!italic><red>Not enough Shards"));
                }
                meta.lore(lore);
                if (bought) meta.setEnchantmentGlintOverride(true);
            });
            items.add(item);
        }
        items.add(button(Material.OAK_DOOR, "<gray><b>Walk On", List.of("<gray>Leave the merchant and go on")));
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        GauntletRun run = runs.runOf(player);
        Member member = runs.memberOf(player);
        if (run == null || member == null) return List.of();
        List<Component> info = new ArrayList<>();
        info.add(TextUtils.parse("<!italic><gray>Bought with this run's Shards,"));
        info.add(TextUtils.parse("<!italic><gray>what you spend is not banked."));
        info.add(TextUtils.parse("<!italic><gray>You can spend: <aqua>" + merchant.allowance(run, member) + " Shards"));
        if (run.members.size() > 1) info.add(TextUtils.parse("<!italic><dark_gray>(your share of the party's pot)"));
        return info;
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        GauntletRun run = runs.runOf(player);
        Member member = runs.memberOf(player);
        if (run == null || member == null) return;
        if (index == shown.size()) {
            runs.merchantDone(player);
            return;
        }
        if (index > shown.size()) return;
        String problem = merchant.buy(runs, player, run, member, shown.get(index).id());
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }

    @Override
    protected void back(Player player) {
        player.closeInventory();
    }
}
