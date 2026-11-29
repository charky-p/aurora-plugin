package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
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
            List<String> lore = new ArrayList<>(List.of("<gray>" + charm.description(), "<dark_gray>Used up when your next run starts", ""));
            if (ready) lore.add("<green>Ready for your next run");
            else if (!unlocked) lore.add("<red>Reach floor " + (int) manager.data().setting("charm_unlock_floor", 30));
            else {
                lore.add("<gray>Price: <light_purple>" + charm.cores() + " Cores");
                lore.add("<yellow>Click to buy");
            }
            items.add(button(material(charm.icon(), Material.AMETHYST_SHARD), "<light_purple><b>" + charm.name(), lore, ready));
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
