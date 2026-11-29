package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;

import java.util.ArrayList;
import java.util.List;

// Prestige: what it resets, what it keeps and gives, and a button that has to be
// clicked twice, the second time within a few seconds
public class PrestigeMenu extends PagedMenu {
    private static final long CONFIRM_MS = 5000;

    private final GauntletManager manager;
    private long armed;

    public PrestigeMenu(GauntletManager manager) {
        super(manager.registry(), "Prestige");
        this.manager = manager;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        GauntletProfile profile = manager.profile(player);
        GauntletPrestige prestige = manager.prestige();
        int now = profile.stat(GauntletPrestige.STAT);
        int next = now + 1;
        double shards = manager.data().setting("prestige_shards", 10);
        double damage = manager.data().setting("prestige_damage", 5);
        String blocker = prestige.blocker(player);
        List<String> lore = new ArrayList<>(List.of(
                "<gray>Start the tower over, stronger.",
                "",
                "<red>Resets: <gray>every gear level (back to",
                "<gray>where it unlocks) and your best floor",
                "<green>Keeps: <gray>talents, pets, relics, ability",
                "<gray>ranks, cosmetics, Shards and Cores",
                "",
                "<gold>Prestige " + next + ": <aqua>+" + Math.round(next * shards) + "% Shards <gray>and <red>+"
                        + Math.round(next * damage) + "% damage <gray>in runs"));
        String cosmetic = GauntletPrestige.cosmeticAt(next);
        if (cosmetic != null) lore.add("<gray>and a new cosmetic: <white>" + cosmetic.replace("suffix_", "suffix ").replace("trail_", "trail "));
        lore.add("");
        boolean confirming = System.currentTimeMillis() - armed < CONFIRM_MS;
        lore.add(blocker != null ? "<red>" + blocker : confirming ? "<red><b>Click again to prestige</b>" : "<yellow>Click to prestige");
        return List.of(button(confirming ? Material.NETHER_STAR : Material.BEACON,
                "<gold><b>Prestige " + (now > 0 ? GauntletPrestige.stars(profile) : ""), lore));
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        GauntletProfile profile = manager.profile(player);
        return List.of(TextUtils.parse("<!italic><gray>Your prestige: <gold>" + profile.stat(GauntletPrestige.STAT)
                        + " <gray>of " + (int) manager.data().setting("prestige_max", 10)),
                TextUtils.parse("<!italic><gray>Needs floor <white>" + (int) manager.data().setting("prestige_floor", 50)
                        + " <gray>(best " + profile.best + ")"));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index != 0) return;
        String blocker = manager.prestige().blocker(player);
        if (blocker != null) {
            TextUtils.error(player, blocker);
            return;
        }
        if (System.currentTimeMillis() - armed >= CONFIRM_MS) {
            armed = System.currentTimeMillis();
            render(player);
            return;
        }
        armed = 0;
        String problem = manager.prestige().prestige(player);
        if (problem != null) TextUtils.error(player, problem);
        player.closeInventory();
    }

    @Override
    protected void back(Player player) {
        manager.openMenu(player);
    }
}
