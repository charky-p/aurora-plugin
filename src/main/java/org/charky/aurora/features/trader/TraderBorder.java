package org.charky.aurora.features.trader;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class TraderBorder implements TraderNode {
    @Override
    public ItemStack getDisplayItem(Player player) {
        // The same border as every menu, with no tooltip
        ItemStack glass = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        glass.editMeta(meta -> meta.setHideTooltip(true));
        return glass;
    }

    @Override
    public void onClick(Player player) {
        // Display only
    }
}
