package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Charm;

import java.util.ArrayList;
import java.util.List;

// Run charms (charms.csv): one-run buffs bought with Cores, each waiting for the next
// run and used up when it starts
public class CharmsMenu extends PagedMenu {
    private final GauntletManager manager;
    private final GauntletRuns runs;
    private final List<Charm> charms;

    public CharmsMenu(GauntletManager manager, GauntletRuns runs) {
        super(manager.registry(), "Run Charms");
        this.manager = manager;
        this.runs = runs;
        this.charms = List.copyOf(manager.data().extras().charms().values());
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        GauntletProfile profile = manager.profile(player);
        boolean unlocked = runs.cores().charmsUnlocked(profile);
        List<ItemStack> items = new ArrayList<>();
        for (Charm charm : charms) {
            boolean ready = profile.charms.contains(charm.id());
            Material icon = Material.matchMaterial(charm.icon());
            ItemStack item = new ItemStack(icon == null || !icon.isItem() ? Material.AMETHYST_SHARD : icon);
            item.editMeta(meta -> {
                meta.displayName(TextUtils.parse("<!italic><light_purple><b>" + charm.name()));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtils.parse("<!italic><gray>" + charm.description()));
                lore.add(TextUtils.parse("<!italic><dark_gray>Used up when your next run starts"));
                lore.add(Component.empty());
                if (ready) lore.add(TextUtils.parse("<!italic><green>Ready for your next run"));
                else if (!unlocked) lore.add(TextUtils.parse("<!italic><red>Reach floor " + (int) manager.data().setting("charm_unlock_floor", 30)));
                else {
                    lore.add(TextUtils.parse("<!italic><gray>Price: <light_purple>" + charm.cores() + " Cores"));
                    lore.add(TextUtils.parse("<!italic><yellow>Click to buy"));
                }
                meta.lore(lore);
                if (ready) meta.setEnchantmentGlintOverride(true);
            });
            items.add(item);
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return List.of(TextUtils.parse("<!italic><gray>One-run buffs for Cores,"),
                TextUtils.parse("<!italic><gray>used up when a run starts."),
                TextUtils.parse("<!italic><gray>Cores: <light_purple>" + manager.profile(player).cores));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index >= charms.size()) return;
        String problem = runs.cores().buyCharm(player, charms.get(index).id());
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }

    @Override
    protected void back(Player player) {
        manager.openMenu(player);
    }
}
