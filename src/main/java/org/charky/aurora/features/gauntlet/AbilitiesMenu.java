package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Ability;

import java.util.ArrayList;
import java.util.List;

// Weapon abilities (abilities.csv): what each one does, its rank and the next rank's
// price (ability_ranks.csv). Sneak + right click uses one in a run
public class AbilitiesMenu extends PagedMenu {
    private final GauntletManager manager;
    private final GauntletRuns runs;
    private final List<Ability> abilities;

    public AbilitiesMenu(GauntletManager manager, GauntletRuns runs) {
        super(manager.registry(), "Abilities");
        this.manager = manager;
        this.runs = runs;
        this.abilities = List.copyOf(manager.data().extras().abilities().values());
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        GauntletProfile profile = manager.profile(player);
        GauntletAbilities using = runs.abilities();
        int max = manager.data().extras().maxAbilityRank();
        List<ItemStack> items = new ArrayList<>();
        for (Ability ability : abilities) {
            GauntletData.Gear gear = manager.data().gear().get(ability.gear());
            boolean owned = profile.owns(ability.gear());
            int rank = using.rank(player, ability.gear());
            Material icon = gear == null ? null : Material.matchMaterial(GauntletGear.iconOf(gear));
            ItemStack item = new ItemStack(icon == null || !icon.isItem() ? Material.BLAZE_ROD : icon);
            item.editMeta(meta -> {
                meta.displayName(TextUtils.parse("<!italic><gold><b>" + ability.name() + "</b> <gray>"
                        + GauntletManager.roman(rank) + (gear == null ? "" : " <dark_gray>(" + gear.name() + ")")));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtils.parse("<!italic><gray>" + ability.description()));
                lore.add(Component.empty());
                if (ability.damage() > 0) {
                    lore.add(TextUtils.parse("<!italic><gray>Damage: <white>" + Math.round(using.damageShare(ability, rank) * 100)
                            + "%</white> of your hit"));
                }
                lore.add(TextUtils.parse("<!italic><gray>Cooldown: <white>" + fmt(using.cooldown(player, ability, rank)) + "s"));
                lore.add(TextUtils.parse("<!italic><dark_gray>Sneak + right click in a run"));
                lore.add(Component.empty());
                if (!owned) {
                    lore.add(TextUtils.parse("<!italic><red>Unlock the " + (gear == null ? ability.gear() : gear.name()) + " in the forge"));
                } else if (rank >= max) {
                    lore.add(TextUtils.parse("<!italic><green>Highest rank"));
                } else {
                    GauntletExtras.AbilityRank next = manager.data().extras().abilityRank(rank + 1);
                    lore.add(TextUtils.parse("<!italic><gray>Rank " + GauntletManager.roman(rank + 1) + ": <aqua>" + next.shards() + " Shards"
                            + (next.cores() > 0 ? " <gray>+ <light_purple>" + next.cores() + " Cores" : "")));
                    lore.add(TextUtils.parse("<!italic><yellow>Click to rank up"));
                }
                meta.lore(lore);
                if (owned && rank > 1) meta.setEnchantmentGlintOverride(true);
            });
            items.add(item);
        }
        return items;
    }

    private static String fmt(double seconds) {
        return seconds == Math.floor(seconds) ? String.valueOf((long) seconds) : String.format("%.1f", seconds);
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        GauntletProfile profile = manager.profile(player);
        return List.of(TextUtils.parse("<!italic><gray>Every weapon has an ability:"),
                TextUtils.parse("<!italic><gray>sneak + right click in a run."),
                TextUtils.parse("<!italic><gray>Not in PvP or duels."),
                TextUtils.parse("<!italic><gray>Shards: <aqua>" + profile.shards + " <gray>Cores: <light_purple>" + profile.cores));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index >= abilities.size()) return;
        String problem = manager.buyAbilityRank(player, abilities.get(index).gear());
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }

    @Override
    protected void back(Player player) {
        manager.openMenu(player);
    }
}
