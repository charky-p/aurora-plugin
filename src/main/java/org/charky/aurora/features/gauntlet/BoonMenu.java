package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;

import java.util.ArrayList;
import java.util.List;

// The boons offered every few floors, one to pick, coloured by rarity. They last for
// this run only. With rerolls left (the Reroll talent) a fresh pick can be drawn
public class BoonMenu extends PagedMenu {
    private static final int REROLL_SLOT = 52;

    private final GauntletRuns runs;

    public BoonMenu(DataRegistry registry, GauntletRuns runs, Player player) {
        super(registry, "Pick a Boon");
        this.runs = runs;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        List<ItemStack> items = new ArrayList<>();
        for (GauntletData.Boon boon : runs.offered(player)) {
            List<String> lore = new ArrayList<>();
            lore.add(boon.colour() + Character.toUpperCase(boon.rarity().charAt(0)) + boon.rarity().substring(1));
            lore.add("<gray>" + boon.description());
            if (boon.legendary()) lore.add("<gold>Evolved from " + evolvedFrom(boon));
            lore.addAll(evolvesInto(player, boon));
            lore.add("");
            lore.add("<gray>Taken: <white>" + runs.stacks(player, boon.id()) + "/" + boon.max());
            lore.add("<yellow>Click to take it");
            items.add(button(material(boon.icon(), Material.NETHER_STAR), boon.colour() + "<b>" + boon.name(), lore,
                    !boon.rarity().equals("common")));
        }
        return items;
    }

    // The legendaries a boon is part of that the player has yet to take: "Evolves with Might into Whirlwind"
    private List<String> evolvesInto(Player player, GauntletData.Boon boon) {
        List<String> hints = new ArrayList<>();
        if (boon.legendary()) return hints;
        for (GauntletData.Boon legendary : registry.getGauntlet().boons().values()) {
            if (!legendary.requires().contains(boon.id()) || runs.stacks(player, legendary.id()) > 0) continue;
            List<String> others = new ArrayList<>();
            for (String id : legendary.requires()) {
                GauntletData.Boon other = registry.getGauntlet().boons().get(id);
                if (!id.equals(boon.id())) others.add(other == null ? id : other.name());
            }
            hints.add("<dark_gray>Evolves with <gray>" + String.join(" + ", others) + " <dark_gray>into " + legendary.colour() + legendary.name());
        }
        return hints;
    }

    // The boons a legendary needs, by name: "Cleave + Might"
    private String evolvedFrom(GauntletData.Boon legendary) {
        List<String> names = new ArrayList<>();
        for (String id : legendary.requires()) {
            GauntletData.Boon boon = registry.getGauntlet().boons().get(id);
            names.add(boon == null ? id : boon.name());
        }
        return String.join(" + ", names);
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return List.of(TextUtils.parse("<!italic><gray>Upgrades for this run only."),
                TextUtils.parse("<!italic><gray>The next floor starts once you pick."));
    }

    @Override
    protected void decorate(Player player, Inventory inventory) {
        int rerolls = runs.rerolls(player);
        if (rerolls <= 0) return;
        ItemStack reroll = new ItemStack(Material.ENDER_EYE);
        reroll.editMeta(meta -> {
            meta.displayName(TextUtils.parse("<!italic><aqua><b>Reroll"));
            meta.lore(List.of(TextUtils.parse("<!italic><gray>A fresh pick of boons"),
                    TextUtils.parse("<!italic><gray>Rerolls left this run: <white>" + rerolls)));
        });
        inventory.setItem(REROLL_SLOT, reroll);
    }

    @Override
    protected void onButtonClick(Player player, int slot) {
        if (slot != REROLL_SLOT) return;
        String problem = runs.reroll(player);
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        List<GauntletData.Boon> offered = runs.offered(player);
        if (index < offered.size()) runs.choose(player, offered.get(index).id());
    }

    // Nothing above it to go back to
    @Override
    protected void back(Player player) {
        player.closeInventory();
    }
}
