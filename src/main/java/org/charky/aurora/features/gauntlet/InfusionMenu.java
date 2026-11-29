package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;

import java.util.ArrayList;
import java.util.List;

// Core infusion: every piece of gear owned, its infusion level and the next one's price.
// Weapons hit harder while held, armour and the shield take damage off, in runs only
public class InfusionMenu extends PagedMenu {
    private final GauntletManager manager;
    private final GauntletRuns runs;
    private List<GauntletData.Gear> shown = List.of();

    public InfusionMenu(GauntletManager manager, GauntletRuns runs) {
        super(manager.registry(), "Core Infusion");
        this.manager = manager;
        this.runs = runs;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        GauntletProfile profile = manager.profile(player);
        GauntletCores cores = runs.cores();
        shown = manager.data().gear().values().stream().filter(gear -> profile.owns(gear.id())).toList();
        double weapon = manager.data().setting("infusion_weapon", 1);
        double armor = manager.data().setting("infusion_armor", 0.5);
        List<ItemStack> items = new ArrayList<>();
        for (GauntletData.Gear gear : shown) {
            int level = cores.infusion(profile, gear.id());
            boolean defensive = GauntletCores.defensive(gear);
            List<String> lore = new ArrayList<>(List.of(defensive
                    ? "<gray>Now: <white>" + GauntletManager.num(level * armor) + "%</white> less damage taken"
                    : "<gray>Now: <white>+" + GauntletManager.num(level * weapon) + "%</white> damage while held", "<dark_gray>In runs only", ""));
            if (level >= cores.infusionMax()) lore.add("<green>Fully infused");
            else {
                lore.add("<gray>Next level: <light_purple>" + cores.infusionCost(level + 1) + " Cores");
                lore.add("<yellow>Click to infuse");
            }
            items.add(button(material(GauntletGear.iconOf(gear), Material.AMETHYST_SHARD),
                    "<light_purple><b>" + gear.name() + "</b> <gray>" + level + "/" + cores.infusionMax(), lore, level > 0));
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return List.of(TextUtils.parse("<!italic><gray>Permanent levels for Cores,"),
                TextUtils.parse("<!italic><gray>on top of the forge's."),
                TextUtils.parse("<!italic><gray>Cores: <light_purple>" + manager.profile(player).cores));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index >= shown.size()) return;
        String problem = runs.cores().infuse(player, shown.get(index).id());
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }

    @Override
    protected void back(Player player) {
        manager.openMenu(player);
    }
}
