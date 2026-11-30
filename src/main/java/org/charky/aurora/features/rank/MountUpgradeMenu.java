package org.charky.aurora.features.rank;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.features.movement.MountManager;
import org.charky.aurora.features.perk.Perk;

import java.util.ArrayList;
import java.util.List;

// One mount bought in /shop: its saddle again, and its Speed and Jump levels for Essence
public class MountUpgradeMenu extends PagedMenu {
    private static final String SPEED = "speed";
    private static final String JUMP = "jump";

    private final Aurora plugin;
    private final Perk perk;

    public MountUpgradeMenu(Aurora plugin, Perk perk) {
        super(plugin.getRegistry(), "Mount Upgrades");
        this.plugin = plugin;
        this.perk = perk;
    }

    private MountManager mounts() {
        return plugin.getMountManager();
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        List<ItemStack> items = new ArrayList<>();
        items.add(button(perk.icon(), perk.display(), List.of("<gray>" + perk.effect(), "", "<action><b>CLICK</b> <gray>for its saddle")));
        items.add(level(player, SPEED, Material.SUGAR, "<aqua><b>Speed", mounts().speedLevel(player, perk)));
        if (MountManager.maxLevel(perk, JUMP) > 0) {
            items.add(level(player, JUMP, Material.RABBIT_FOOT, "<green><b>Jump", mounts().jumpLevel(player, perk)));
        }
        return items;
    }

    private ItemStack level(Player player, String stat, Material icon, String title, int now) {
        int max = MountManager.maxLevel(perk, stat);
        int essence = plugin.getRankManager().essenceOf(player);
        List<String> lore = new ArrayList<>(List.of("<gray>Level <white>" + now + "/" + max, ""));
        if (now >= max) {
            lore.add("<green>Highest level");
        } else {
            int price = MountManager.price(perk, stat, now + 1);
            lore.add("<gray>Next: <gold>" + String.format("%,d", price) + " Essence");
            lore.add(essence >= price ? "<action><b>CLICK</b> <gray>to upgrade" : "<red>" + String.format("%,d", price - essence) + " more Essence needed");
        }
        return button(icon, title, lore);
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return List.of(TextUtils.parse("<!italic><gray>Faster and higher with every level."),
                TextUtils.parse("<!italic><gray>Your Essence: <gold>" + String.format("%,d", plugin.getRankManager().essenceOf(player))));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        String problem = switch (index) {
            case 0 -> {
                mounts().giveSaddle(player, perk.mount());
                yield null;
            }
            case 1 -> mounts().buyLevel(player, perk, SPEED);
            case 2 -> MountManager.maxLevel(perk, JUMP) > 0 ? mounts().buyLevel(player, perk, JUMP) : null;
            default -> null;
        };
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }

    @Override
    protected void back(Player player) {
        new RankShopMenu(plugin).open(player);
    }
}
