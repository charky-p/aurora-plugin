package org.charky.aurora.features.booster;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.models.BoosterModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// /a Boosters: every booster the player owns, with how many, clicked to turn one on.
// The info button lists what is on now, theirs and the server's
public class BoostersMenu extends PagedMenu {
    private final Boosters boosters;

    public BoostersMenu(DataRegistry registry, Boosters boosters) {
        super(registry, "<#FFE14D><b>Boosters");
        this.boosters = boosters;
    }

    // The ids owned, in boosters.csv order
    private List<String> owned(Player player) {
        Map<String, Integer> mine = boosters.owned(player.getUniqueId());
        return registry.getBoosters().keySet().stream().filter(id -> mine.getOrDefault(id, 0) > 0).toList();
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        Map<String, Integer> mine = boosters.owned(player.getUniqueId());
        List<ItemStack> entries = new ArrayList<>();
        for (String id : owned(player)) {
            BoosterModel booster = registry.getBooster(id);
            List<String> lore = new ArrayList<>();
            lore.add(booster.global() ? "<gray>For <white>everyone online" : "<gray>For <white>you<gray>, counting down while you play");
            lore.add("<#FFE14D>" + Boosters.effect(booster) + " <gray>for " + booster.minutes + " minutes");
            lore.add("");
            lore.add("<gray>You have <white>" + mine.get(id));
            lore.add("<dark_gray>One of the same already on lasts longer");
            lore.add("");
            lore.add(Style.action("to turn on"));
            ItemStack item = button(material(booster.icon, Material.EXPERIENCE_BOTTLE),
                    (booster.global() ? "<gradient:#FFE14D:#FFB84D><b>" : "<#FFE14D><b>") + booster.name, lore, booster.global());
            item.setAmount(Math.clamp(mine.get(id), 1, 64));
            entries.add(item);
        }
        return entries;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        List<String> lines = new ArrayList<>();
        Map<String, Boosters.Personal> mine = boosters.active(player.getUniqueId());
        Map<String, Boosters.Global> server = boosters.globals();
        if (mine.isEmpty() && server.isEmpty()) lines.add("<gray>No boosters on right now.");
        for (String stat : Boosters.STATS) {
            Boosters.Personal on = mine.get(stat);
            if (on != null) lines.add("<#FFE14D>⚡ <white>" + Boosters.effect(stat, on.amount(), false) + " <gray>" + Boosters.clock(on.remainingMs()));
        }
        for (Map.Entry<String, Boosters.Global> entry : server.entrySet()) {
            Boosters.Global on = entry.getValue();
            lines.add("<#FFB84D>⚡ <white>" + Boosters.effect(entry.getKey(), on.amount(), true) + " <gray>"
                    + Boosters.clock(on.endsAt() - System.currentTimeMillis()) + " <dark_gray>(" + on.activator() + ")");
        }
        lines.add("");
        lines.add("<dark_gray>Boosters come from Cosmetic Crates");
        lines.add("<dark_gray>and every 10th level.");
        return lore(lines);
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        List<String> ids = owned(player);
        if (index < 0 || index >= ids.size()) return;
        String problem = boosters.activate(player, ids.get(index));
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }
}
