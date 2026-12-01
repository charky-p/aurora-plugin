package org.charky.aurora.features.tool;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.util.TextUtils;

// A player's tools are theirs alone, so nobody can boost a friend with a better pick
// or armour. A tool can't be dropped or put in a chest or any other inventory that is
// not the player's own, nobody picks up someone else's (one left on a death drops
// stays for its owner), and a tool of someone else's that got through anyway mines
// and hits nothing (MineListener and AutoMines check ToolManager.someoneElses too).
// Tools name their owner when they are drawn (ToolManager.build); the Gauntlet's kit
// tools have no owner and are left alone
public class ToolBinding implements Listener {
    private static final String KEPT = "Your tools stay with you.";

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (ToolManager.owner(event.getItemDrop().getItemStack()) == null) return;
        event.setCancelled(true);
        TextUtils.error(event.getPlayer(), KEPT);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && ToolManager.someoneElses(player, event.getItem().getItemStack())) {
            event.setCancelled(true);
        }
    }

    // Into a chest, a furnace, a trade: any open inventory that is not the player's own.
    // Plugin menus cancel their own clicks first, so this only sees real containers
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        if (own(top)) return;
        boolean intoTop = event.getClickedInventory() == top;
        ItemStack moving = null;
        if (event.isShiftClick() && !intoTop) moving = event.getCurrentItem();
        else if (intoTop && event.getClick() == ClickType.NUMBER_KEY) moving = player.getInventory().getItem(event.getHotbarButton());
        else if (intoTop && event.getClick() == ClickType.SWAP_OFFHAND) moving = player.getInventory().getItemInOffHand();
        else if (intoTop) moving = event.getCursor();
        if (ToolManager.owner(moving) == null) return;
        event.setCancelled(true);
        TextUtils.error(player, KEPT);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (ToolManager.owner(event.getOldCursor()) == null) return;
        Inventory top = event.getView().getTopInventory();
        if (own(top)) return;
        int topSize = top.getSize();
        if (event.getRawSlots().stream().anyMatch(slot -> slot < topSize)) event.setCancelled(true);
    }

    // A weapon of someone else's deals nothing
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player
                && ToolManager.someoneElses(player, player.getInventory().getItemInMainHand())) {
            event.setCancelled(true);
            player.sendActionBar(TextUtils.parse("<bad><b>That isn't your weapon"));
        }
    }

    // The player's own inventory and crafting grid, where tools may go
    private static boolean own(Inventory top) {
        InventoryType type = top.getType();
        return type == InventoryType.CRAFTING || type == InventoryType.PLAYER || type == InventoryType.CREATIVE;
    }
}
