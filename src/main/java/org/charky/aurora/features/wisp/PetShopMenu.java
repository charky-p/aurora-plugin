package org.charky.aurora.features.wisp;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.models.PetModel;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// The pets on sale for Coins: one of each kind whose zone is released and whose
// region the player has the level for. Back leads to the wisp
public class PetShopMenu extends PagedMenu {
    private final WispManager wisps;
    private final PlayerManager players;
    private final WispMenu wisp;

    public PetShopMenu(DataRegistry registry, WispManager wisps, PlayerManager players, WispMenu wisp) {
        super(registry, "<good><b>Pet Shop");
        this.wisps = wisps;
        this.players = players;
        this.wisp = wisp;
    }

    private List<Map.Entry<String, PetModel>> forSale(Player player) {
        PlayerData data = players.get(player);
        int level = data == null ? 0 : data.getLevel();
        List<Map.Entry<String, PetModel>> sale = new ArrayList<>();
        for (Map.Entry<String, PetModel> entry : registry.getPets().entrySet()) {
            String zone = entry.getValue().zone;
            if (!registry.getRegions().isZoneReleased(zone)) continue;
            if (!registry.getRegions().reached(zone, level, data == null ? 0 : data.getPrestige())) continue;
            sale.add(entry);
        }
        return sale;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        List<ItemStack> entries = new ArrayList<>();
        for (Map.Entry<String, PetModel> entry : forSale(player)) {
            PetModel pet = entry.getValue();
            List<String> lore = new ArrayList<>(WispMenu.statLines(registry, pet, 1));
            lore.add("");
            lore.add("<gray>Price <#FFD84D>" + String.format("%,d", pet.price) + " ⛃");
            lore.add("<dark_gray>Also found mining its zone");
            lore.add("");
            lore.add(Style.action("to buy"));
            entries.add(button(material(pet.item, Material.STONE), "<white><b>" + pet.name, lore));
        }
        return entries;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        PlayerData data = players.get(player);
        return lore(List.of("<gray>Your Coins <#FFD84D>" + String.format("%,d", data == null ? 0 : data.getCoins()) + " ⛃",
                "<dark_gray>More pets open with each region"));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        List<Map.Entry<String, PetModel>> sale = forSale(player);
        if (index < 0 || index >= sale.size()) return;
        String problem = wisps.buy(player, sale.get(index).getKey());
        if (problem != null) TextUtils.error(player, problem);
        else TextUtils.success(player, "You bought a " + sale.get(index).getValue().name);
        render(player);
    }

    @Override
    protected void back(Player player) {
        wisp.open(player);
    }
}
