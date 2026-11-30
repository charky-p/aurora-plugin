package org.charky.aurora.common.menu;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.system.commands.MenuCommand;
import org.charky.aurora.features.trader.TraderClose;
import org.charky.aurora.features.trader.TraderMenu;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

// A 6 row chest with a glass border, 28 entries a page and a row of controls.
// Its title and every button name are in small caps (Style), the same as every menu.
// View only, PagedMenuListener cancels every click and passes it here
public abstract class PagedMenu implements InventoryHolder {
    private static final int SIZE = 54;

    // Bottom row controls, slots 46 and 52 are left free for subclass buttons
    private static final int BACK_SLOT = 45;
    private static final int PREVIOUS_SLOT = 48;
    private static final int INFO_SLOT = 49;
    private static final int NEXT_SLOT = 50;
    private static final int CLOSE_SLOT = 53;

    // Everything inside the glass border, 4 rows of 7
    private static final int[] ENTRY_SLOTS = innerSlots();

    protected final DataRegistry registry;
    private final Inventory inventory;
    private final Component name;
    private int page = 0;

    protected PagedMenu(DataRegistry registry, String name) {
        this.registry = registry;
        this.name = TextUtils.parse("<!italic>" + name);
        this.inventory = Bukkit.createInventory(this, SIZE, TextUtils.parse("<dark_gray><sc>" + name));
    }

    // What fills the pages, built fresh on every draw
    protected abstract List<ItemStack> entries(Player player);

    // Lines on the info item, above the page number
    protected abstract List<Component> info(Player player, List<ItemStack> entries);

    // Index into entries, across all pages
    protected void onEntryClick(Player player, int index) {}

    // For menus where a right click does something else, like using a key
    protected void onEntryClick(Player player, int index, boolean rightClick) {
        onEntryClick(player, index);
    }

    // Where the Back button leads: the Aurora menu, unless a menu has one above it
    protected void back(Player player) {
        TraderMenu hub = registry.getGui(MenuCommand.HUB_ID);
        if (hub != null) hub.onClick(player);
    }

    // Extra buttons in the free slots
    protected void decorate(Player player, Inventory inventory) {}

    protected void onButtonClick(Player player, int slot) {}

    public void open(Player player) {
        render(player);
        player.openInventory(inventory);
        Sounds.PAGE.play(player);
    }

    public void handleClick(Player player, int slot, boolean rightClick) {
        switch (slot) {
            case PREVIOUS_SLOT -> turnPage(player, page - 1);
            case NEXT_SLOT -> turnPage(player, page + 1);
            case CLOSE_SLOT -> TraderClose.close(player);
            case BACK_SLOT -> back(player);
            default -> {
                int position = entryPosition(slot);
                if (position >= 0) onEntryClick(player, page * ENTRY_SLOTS.length + position, rightClick);
                else onButtonClick(player, slot);
            }
        }
    }

    // Redrawn in place so turning a page does not reopen the window
    protected void render(Player player) {
        inventory.clear();

        ItemStack glass = button(Material.BLACK_STAINED_GLASS_PANE, null);
        for (int slot = 0; slot < SIZE; slot++) {
            int row = slot / 9, col = slot % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) inventory.setItem(slot, glass);
        }

        List<ItemStack> entries = entries(player);
        int pages = pageCount(entries.size());
        page = Math.min(page, pages - 1);

        int start = page * ENTRY_SLOTS.length;
        for (int i = 0; i < ENTRY_SLOTS.length && start + i < entries.size(); i++) {
            inventory.setItem(ENTRY_SLOTS[i], entries.get(start + i));
        }

        if (page > 0) inventory.setItem(PREVIOUS_SLOT, button(Material.ARROW, "<action>Previous Page"));
        if (page < pages - 1) inventory.setItem(NEXT_SLOT, button(Material.ARROW, "<action>Next Page"));

        inventory.setItem(BACK_SLOT, button(Material.ARROW, "<bad>Back"));

        List<Component> lore = new ArrayList<>(info(player, entries));
        lore.add(TextUtils.parse("<!italic><gray>Page <white>" + (page + 1) + "<gray>/<white>" + pages));
        ItemStack info = new ItemStack(Material.BOOK);
        info.editMeta(meta -> {
            meta.displayName(name);
            meta.lore(lore);
        });
        inventory.setItem(INFO_SLOT, info);

        inventory.setItem(CLOSE_SLOT, button(Material.BARRIER, "<bad>Close"));
        decorate(player, inventory);
    }

    private void turnPage(Player player, int target) {
        if (target < 0 || target >= pageCount(entries(player).size())) return;

        page = target;
        render(player);
        Sounds.PAGE.play(player);
    }

    // For a menu with tabs: a new tab starts on its first page
    protected void firstPage() {
        page = 0;
    }

    static int pageCount(int entries) {
        return Math.max(1, (entries + ENTRY_SLOTS.length - 1) / ENTRY_SLOTS.length);
    }

    private static int entryPosition(int slot) {
        for (int i = 0; i < ENTRY_SLOTS.length; i++) {
            if (ENTRY_SLOTS[i] == slot) return i;
        }
        return -1;
    }

    // Null name hides the tooltip, for the glass border
    protected static ItemStack button(Material material, String name) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            if (name == null) meta.setHideTooltip(true);
            else meta.displayName(TextUtils.parse("<!italic><sc>" + name));
        });
        return item;
    }

    // A named item with lines of lore, an empty line a gap, and none of the vanilla
    // tooltip lines (attributes, stored enchantments) a menu button doesn't want
    protected static ItemStack button(Material material, String name, List<String> lore) {
        return dress(new ItemStack(material), name, lore, false);
    }

    // The same, glowing when asked: owned, equipped, levelled
    protected static ItemStack button(Material material, String name, List<String> lore, boolean glow) {
        return dress(new ItemStack(material), name, lore, glow);
    }

    // An item made into a menu button: named in small caps, lore, vanilla tooltip lines hidden
    public static ItemStack dress(ItemStack item, String name, List<String> lore, boolean glow) {
        item.editMeta(meta -> {
            meta.displayName(TextUtils.parse("<!italic><sc>" + name));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            meta.lore(lore(lore));
            if (glow) meta.setEnchantmentGlintOverride(true);
        });
        return item;
    }

    // A material by its name from the data, the fallback when it is no item
    protected static Material material(String name, Material fallback) {
        Material material = name == null ? null : Material.matchMaterial(name);
        return material == null || !material.isItem() ? fallback : material;
    }

    // A player's head, named, with lines of lore
    protected static ItemStack head(Player owner, String name, List<String> lore) {
        ItemStack item = button(Material.PLAYER_HEAD, name, lore);
        item.editMeta(SkullMeta.class, meta -> meta.setOwningPlayer(owner));
        return item;
    }

    // Lines of lore, not in italics, an empty line a gap
    public static List<Component> lore(List<String> lines) {
        List<Component> lore = new ArrayList<>();
        for (String line : lines) lore.add(line.isEmpty() ? Component.empty() : TextUtils.parse("<!italic>" + line));
        return lore;
    }

    private static int[] innerSlots() {
        int[] slots = new int[28];
        int i = 0;
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) slots[i++] = row * 9 + col;
        }
        return slots;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
