package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Relic;
import org.charky.aurora.features.spawner.MobData;

import java.util.ArrayList;
import java.util.List;

// The relic book: every boss's relic, "???" until found, and which are equipped.
// Clicking a found relic equips it or takes it off
public class RelicsMenu extends PagedMenu {
    private final GauntletManager manager;
    private final GauntletRuns runs;
    private final List<Relic> relics;

    public RelicsMenu(GauntletManager manager, GauntletRuns runs) {
        super(manager.registry(), "Relics");
        this.manager = manager;
        this.runs = runs;
        this.relics = List.copyOf(manager.data().extras().relics().values());
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        GauntletProfile profile = manager.profile(player);
        List<ItemStack> items = new ArrayList<>();
        for (Relic relic : relics) {
            boolean found = profile.relics.contains(relic.id());
            boolean worn = profile.equipped.contains(GauntletProfile.RELIC + ":" + relic.id());
            MobData boss = manager.registry().getMob(relic.boss());
            String bossName = boss == null ? relic.boss() : PlainTextComponentSerializer.plainText().serialize(boss.displayName());
            List<String> lore = new ArrayList<>();
            if (found) lore.add("<gray>" + relic.description());
            lore.add("<dark_gray>Dropped by " + bossName);
            lore.add("");
            lore.add(!found ? "<gray>Beat its boss to find it" : worn ? "<green>Equipped <yellow>(click to take off)" : "<yellow>Click to equip");
            items.add(button(found ? material(relic.icon(), Material.NETHER_STAR) : Material.GRAY_DYE,
                    found ? "<gold><b>" + relic.name() : "<dark_gray><b>???", lore, worn));
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        GauntletProfile profile = manager.profile(player);
        int slots = runs.relics().slots(player);
        return List.of(TextUtils.parse("<!italic><gray>A boss drops its relic the"),
                TextUtils.parse("<!italic><gray>first time you beat it."),
                TextUtils.parse("<!italic><gray>Equipped: <white>" + profile.equippedRelics().size() + "/" + slots),
                TextUtils.parse("<!italic><gray>Found: <white>" + profile.relics.size() + "/" + relics.size()));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index >= relics.size()) return;
        String problem = runs.relics().toggle(player, relics.get(index).id());
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }

    @Override
    protected void back(Player player) {
        manager.openMenu(player);
    }
}
