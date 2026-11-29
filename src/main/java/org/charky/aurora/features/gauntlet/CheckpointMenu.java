package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;

import java.util.ArrayList;
import java.util.List;

// Where a run starts, for players past a boss floor: floor 1, or the floor after any
// boss floor they have cleared. Starting later skips the floors before (they pay
// nothing) and hands out their boons at random. Heat makes the run harder
// and pay more; Hard Mode raises the floors below the party's gear to its level
public class CheckpointMenu extends PagedMenu {
    private static final int HEAT_SLOT = 46;
    private static final int HARD_SLOT = 47;
    private final GauntletManager manager;
    private final GauntletRuns runs;

    public CheckpointMenu(GauntletManager manager, GauntletRuns runs) {
        super(manager.registry(), "Start a Run");
        this.manager = manager;
        this.runs = runs;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        int every = Math.max(1, (int) manager.data().setting("boon_every", 5));
        List<ItemStack> items = new ArrayList<>();
        for (int floor : runs.checkpoints(player)) {
            List<String> lore = floor == 1 ? List.of("<gray>From the bottom of the tower", "", "<yellow>Click to start here")
                    : List.of("<gray>Skips floors 1-" + (floor - 1) + ", no Shards for them",
                    "<gray>Starts with <white>" + (floor - 1) / every + "</white> random boons", "", "<yellow>Click to start here");
            items.add(button(floor == 1 ? Material.IRON_SWORD : Material.LODESTONE, "<red><b>Floor " + floor, lore));
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return List.of(TextUtils.parse("<!italic><gray>Clear a boss floor to start"),
                TextUtils.parse("<!italic><gray>after it next time. Heat and"),
                TextUtils.parse("<!italic><gray>Hard Mode are below."));
    }

    @Override
    protected void decorate(Player player, Inventory inventory) {
        int unlocked = runs.heatUnlocked(player);
        GauntletData data = manager.data();
        int heat = runs.heat(player);
        List<String> heatLore = unlocked == 0
                ? List.of("<gray>Harder runs that pay more.", "<gray>Unlocks at best floor <white>" + (int) data.setting("heat_first", 15))
                : List.of("<gray>Mobs: <white>+" + Math.round(heat * data.setting("heat_health", 25))
                        + "% health, +" + Math.round(heat * data.setting("heat_damage", 15)) + "% hits",
                "<gray>Shards: <aqua>+" + Math.round(heat * data.setting("heat_shards", 30)) + "%", "", "<yellow>Click to change");
        inventory.setItem(HEAT_SLOT, button(heat > 0 ? Material.BLAZE_POWDER : Material.GUNPOWDER,
                "<gold><b>Heat " + heat + (unlocked > 0 ? " <gray>/ " + unlocked : ""), heatLore));
        inventory.setItem(HARD_SLOT, hardButton(player));
    }

    // Hard Mode: on or off, and what it does at the party's gear
    private ItemStack hardButton(Player player) {
        int hard = runs.hardFloor(player);
        boolean on = runs.hardChosen(player);
        List<String> lore = hard <= 1 ? List.of("<gray>Floors below your gear's level play", "<gray>and pay at it. Upgrade gear first.")
                : List.of("<gray>Floors below <white>" + hard + "</white> play and pay", "<gray>as floor " + hard + ", where your gear stands,",
                "<gray>and every floor pays <aqua>+" + Math.round(manager.data().setting("hard_shards", 25)) + "%</aqua> Shards.",
                "<gray>Bosses keep their Cores.", "", "<yellow>Click to turn it " + (on ? "off" : "on"));
        return button(on ? Material.NETHERITE_SWORD : Material.STONE_SWORD, "<dark_red><b>Hard Mode " + (on ? "<green>ON" : "<gray>OFF"), lore);
    }

    @Override
    protected void onButtonClick(Player player, int slot) {
        if (slot == HARD_SLOT && runs.hardFloor(player) > 1) {
            runs.toggleHard(player);
            render(player);
            return;
        }
        if (slot != HEAT_SLOT || runs.heatUnlocked(player) == 0) return;
        runs.nextHeat(player);
        render(player);
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        List<Integer> floors = runs.checkpoints(player);
        if (index >= floors.size()) return;
        String problem = runs.begin(player, floors.get(index));
        if (problem != null) TextUtils.error(player, problem);
    }

    @Override
    protected void back(Player player) {
        manager.openMenu(player);
    }
}
