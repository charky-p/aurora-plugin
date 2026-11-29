package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;

import java.util.ArrayList;
import java.util.List;

// Which kind of duel to challenge someone to (duel_modes.csv): Classic is the ranked one
public class DuelModeMenu extends PagedMenu {
    private final GauntletManager manager;
    private final Player target;
    private List<GauntletExtras.DuelMode> modes = List.of();

    public DuelModeMenu(GauntletManager manager, Player target) {
        super(manager.registry(), "Duel " + target.getName());
        this.manager = manager;
        this.target = target;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        modes = manager.duels().modes();
        List<ItemStack> items = new ArrayList<>();
        for (GauntletExtras.DuelMode mode : modes) {
            Material icon = Material.matchMaterial(mode.icon());
            items.add(button(icon == null || !icon.isItem() ? Material.IRON_SWORD : icon, mode.name(), List.of(
                    "<gray>" + mode.description(), mode.ranked() ? "<gold>Ranked" : "<dark_gray>Unranked", "",
                    "<yellow>Click to challenge " + target.getName())));
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return List.of(TextUtils.parse("<!italic><gray>Pick the kind of duel."),
                TextUtils.parse("<!italic><gray>Only ranked duels move your rating."));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index >= modes.size()) return;
        String problem = manager.duels().challenge(player, target, modes.get(index).id());
        if (problem != null) TextUtils.error(player, problem);
        player.closeInventory();
    }

    @Override
    protected void back(Player player) {
        new DuelMenu(manager).open(player);
    }
}
