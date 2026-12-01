package org.charky.aurora.features.wisp;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.data.StatData;
import org.charky.aurora.core.models.PetModel;
import org.charky.aurora.core.models.WispModel;
import org.charky.aurora.features.player.PlayerManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

// /a -> Aurora Wisp: every pet the player owns, the carried ones first, each with its
// rarity. A click opens the pet (PetMenu): put it on or off, feed it, sell it. At the top the pet shop,
// in the bottom row the two upgrades: more slots and faster pet XP
public class WispMenu extends PagedMenu {
    private static final int SHOP_SLOT = 4;
    private static final int SLOTS_SLOT = 46;
    private static final int SPEED_SLOT = 52;
    // The stats a pet gives, in the order they are listed
    static final List<String> STATS = List.of("fortune", "xp_boost", "coin_boost", "essence_boost");

    private final WispManager wisps;
    private final PlayerManager players;

    public WispMenu(DataRegistry registry, WispManager wisps, PlayerManager players) {
        super(registry, "<accent><b>Aurora Wisp");
        this.wisps = wisps;
        this.players = players;
    }

    // Carried first by slot, then the rest with the best kinds first
    private List<OwnedPet> listed(Player player) {
        List<String> order = new ArrayList<>(registry.getPets().keySet());
        return wisps.owned(player.getUniqueId()).stream()
                .sorted(Comparator.comparing((OwnedPet pet) -> !pet.carried())
                        .thenComparingInt(OwnedPet::slot)
                        .thenComparing(pet -> -order.indexOf(pet.pet()))
                        .thenComparing(pet -> -pet.level()))
                .toList();
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        List<ItemStack> entries = new ArrayList<>();
        for (OwnedPet pet : listed(player)) {
            PetModel model = registry.getPet(pet.pet());
            if (model == null) continue;
            entries.add(petItem(registry, wisps, pet, model, List.of("", Style.action("to open"))));
        }
        return entries;
    }

    // An owned pet as it is shown: its rarity and name, what it gives with its rarity,
    // its level and XP, whether it rides the wisp, then any extra lines
    static ItemStack petItem(DataRegistry registry, WispManager wisps, OwnedPet pet, PetModel model, List<String> extra) {
        List<String> lore = new ArrayList<>();
        lore.add(wisps.rarityName(pet.rarity()) + " <dark_gray>x" + String.valueOf(wisps.multiplier(pet.rarity())).replaceAll("\\.0$", ""));
        lore.addAll(statLines(registry, model, pet.level(), wisps.multiplier(pet.rarity())));
        lore.add("");
        if (pet.level() >= WispManager.MAX_LEVEL) lore.add("<gray>Level <white>" + pet.level() + " <good>(max)");
        else lore.add("<gray>Level <white>" + pet.level() + " <dark_gray>(" + Style.compact(pet.xp()) + "/"
                + Style.compact(WispManager.xpForNext(pet.level())) + " XP)");
        lore.add(pet.carried() ? "<good>On your wisp" : "<dark_gray>Not carried");
        lore.addAll(extra);
        return button(material(model.item, Material.STONE), "<white><b>" + model.name + " <gray>Lv " + pet.level(), lore, pet.carried());
    }

    // "☘ Fortune +1.2" and the rest, what a pet of this kind gives at a level
    static List<String> statLines(DataRegistry registry, PetModel pet, int level) {
        return statLines(registry, pet, level, 1.0);
    }

    // As above, times a rarity's multiplier
    static List<String> statLines(DataRegistry registry, PetModel pet, int level, double multiplier) {
        List<String> lines = new ArrayList<>();
        for (String id : STATS) {
            double value = WispManager.statAt(pet, id, level) * multiplier;
            StatData stat = registry.getStat(id);
            if (value <= 0 || stat == null) continue;
            lines.add(stat.line(value) + (id.endsWith("_boost") ? "%" : ""));
        }
        return lines;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        UUID uuid = player.getUniqueId();
        List<String> lines = new ArrayList<>();
        lines.add("<gray>Carrying <white>" + wisps.carried(uuid).size() + "/" + wisps.upgradeValue(uuid, WispManager.SLOTS) + " <gray>pets");
        for (String id : STATS) {
            StatData stat = registry.getStat(id);
            double value = wisps.bonus(uuid, id);
            if (stat != null && value > 0) lines.add(stat.line(value) + (id.endsWith("_boost") ? "%" : ""));
        }
        return lore(lines);
    }

    @Override
    protected void decorate(Player player, Inventory inventory) {
        UUID uuid = player.getUniqueId();
        inventory.setItem(SHOP_SLOT, button(Material.EMERALD, "<good><b>Custom Pets", List.of(
                "<gray>Adopt companion pets like", "<gray>Wolf, Cat, Fox and more.", "", Style.action("to open"))));
        inventory.setItem(SLOTS_SLOT, upgradeButton(uuid, WispManager.SLOTS, Material.BEACON, "<accent><b>More Slots",
                "Slots", ""));
        inventory.setItem(SPEED_SLOT, upgradeButton(uuid, WispManager.SPEED, Material.CLOCK, "<accent><b>Faster Pets",
                "Pet XP", "%"));
    }

    private ItemStack upgradeButton(UUID uuid, String kind, Material icon, String name, String what, String unit) {
        WispModel next = wisps.nextUpgrade(uuid, kind);
        List<String> lore = new ArrayList<>();
        lore.add("<gray>" + what + " <white>" + wisps.upgradeValue(uuid, kind) + unit);
        if (next == null) {
            lore.add("<good>Maxed");
        } else {
            lore.add("<gray>Next <white>" + next.value + unit);
            lore.add("");
            lore.add("<gray>Cost <#FFD84D>" + Style.coins(next.cost) + " ⛃");
            lore.add("");
            lore.add(Style.action("to upgrade"));
        }
        return button(icon, name, lore);
    }

    @Override
    protected void onEntryClick(Player player, int index, boolean rightClick) {
        List<OwnedPet> listed = listed(player);
        if (index < 0 || index >= listed.size()) return;
        new PetMenu(registry, wisps, players, this, listed.get(index)).open(player);
    }

    @Override
    protected void onButtonClick(Player player, int slot) {
        if (slot == SHOP_SLOT) {
            new PetShopMenu(registry, wisps, players, this).open(player);
            return;
        }
        String kind = slot == SLOTS_SLOT ? WispManager.SLOTS : slot == SPEED_SLOT ? WispManager.SPEED : null;
        if (kind == null) return;
        String problem = wisps.upgrade(player, kind);
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }
}
