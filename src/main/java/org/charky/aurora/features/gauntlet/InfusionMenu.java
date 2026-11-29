package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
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
            Material icon = Material.matchMaterial(GauntletGear.iconOf(gear));
            ItemStack item = new ItemStack(icon == null || !icon.isItem() ? Material.AMETHYST_SHARD : icon);
            item.editMeta(meta -> {
                meta.displayName(TextUtils.parse("<!italic><light_purple><b>" + gear.name() + "</b> <gray>" + level + "/" + cores.infusionMax()));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtils.parse(defensive
                        ? "<!italic><gray>Now: <white>" + fmt(level * armor) + "%</white> less damage taken"
                        : "<!italic><gray>Now: <white>+" + fmt(level * weapon) + "%</white> damage while held"));
                lore.add(TextUtils.parse("<!italic><dark_gray>In runs only"));
                lore.add(Component.empty());
                if (level >= cores.infusionMax()) {
                    lore.add(TextUtils.parse("<!italic><green>Fully infused"));
                } else {
                    lore.add(TextUtils.parse("<!italic><gray>Next level: <light_purple>" + cores.infusionCost(level + 1) + " Cores"));
                    lore.add(TextUtils.parse("<!italic><yellow>Click to infuse"));
                }
                meta.lore(lore);
                if (level > 0) meta.setEnchantmentGlintOverride(true);
            });
            items.add(item);
        }
        return items;
    }

    private static String fmt(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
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
