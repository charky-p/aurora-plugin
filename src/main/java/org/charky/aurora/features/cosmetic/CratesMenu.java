package org.charky.aurora.features.cosmetic;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;

import java.util.ArrayList;
import java.util.List;

// Every Cosmetic Crate (crates.csv), with its price and how many of its cosmetics the
// player owns. Clicking one opens it
public class CratesMenu extends PagedMenu {
    private final Plugin plugin;
    private final CosmeticCrate crates;
    private final Runnable back;
    private List<CosmeticCrate.Crate> shown = List.of();

    public CratesMenu(Plugin plugin, CosmeticCrate crates, DataRegistry registry, Runnable back) {
        super(registry, "Cosmetic Crates");
        this.plugin = plugin;
        this.crates = crates;
        this.back = back;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        shown = crates.crates();
        List<ItemStack> items = new ArrayList<>();
        for (CosmeticCrate.Crate crate : shown) {
            CosmeticCrate.Wallet wallet = crates.wallet(crate.currency());
            items.add(button(crate.icon(), crate.name(), List.of(
                    "<gray>" + crate.description(),
                    "",
                    "<gray>Price: " + wallet.name() + " " + crate.price(),
                    "<gray>Owned: <white>" + crates.owned(player, crate) + "/" + crate.prizes().size(),
                    "",
                    "<action><b>CLICK</b> <gray>to look inside")));
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return List.of(TextUtils.parse("<!italic><gray>Each crate has cosmetics"),
                TextUtils.parse("<!italic><gray>no other crate gives."));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index >= shown.size()) return;
        new CrateMenu(plugin, crates, shown.get(index).id(), registry, () -> open(player)).open(player);
    }

    @Override
    protected void back(Player player) {
        back.run();
    }
}
