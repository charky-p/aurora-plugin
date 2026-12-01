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

// One pet, opened from the wisp: what it gives, and a button for each thing to do with
// it, so it works on Bedrock too: put it on the wisp or take it off, feed it Coins for
// a level (WispManager.XP_PER_COIN), sell it. Back leads to the wisp
public class PetMenu extends PagedMenu {
    private static final int TOGGLE = 1;
    private static final int FEED = 2;
    private static final int SELL = 3;

    private final WispManager wisps;
    private final PlayerManager players;
    private final WispMenu wisp;
    private final OwnedPet pet;

    public PetMenu(DataRegistry registry, WispManager wisps, PlayerManager players, WispMenu wisp, OwnedPet pet) {
        super(registry, "<accent><b>Pet");
        this.wisps = wisps;
        this.players = players;
        this.wisp = wisp;
        this.pet = pet;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        PetModel model = registry.getPet(pet.pet());
        if (model == null || !wisps.owned(player.getUniqueId()).contains(pet)) return List.of();
        List<ItemStack> entries = new ArrayList<>();
        entries.add(WispMenu.petItem(registry, wisps, pet, model, List.of()));

        entries.add(button(pet.carried() ? Material.RED_DYE : Material.LIME_DYE,
                pet.carried() ? "<bad><b>Take off" : "<good><b>Put on your wisp",
                List.of(pet.carried() ? "<gray>Frees its wisp slot." : "<gray>Its stats count while it rides.",
                        "", Style.action(pet.carried() ? "to take it off" : "to put it on"))));

        List<String> feed = new ArrayList<>();
        if (pet.level() >= WispManager.MAX_LEVEL) {
            feed.add("<good>At the top level.");
        } else {
            PlayerData data = players.get(player);
            double cost = WispManager.feedCost(pet);
            feed.add("<gray>Takes it to level <white>" + (pet.level() + 1));
            feed.add("<gray>Cost <#FFD84D>" + Style.coins(cost) + " ⛃");
            feed.add("<gray>Your Coins <#FFD84D>" + Style.coins(data == null ? 0 : data.getCoins()) + " ⛃");
            feed.add("");
            feed.add(data != null && data.getCoins() >= cost ? Style.action("to feed it") : "<bad>Not enough Coins");
        }
        entries.add(button(Material.GOLDEN_CARROT, "<#FFD84D><b>Feed", feed));

        entries.add(button(Material.GOLD_INGOT, "<#FFD84D><b>Sell", List.of(
                "<gray>For <#FFD84D>" + Style.coins(wisps.sellPrice(pet)) + " ⛃",
                "<bad>It is gone for good.", "", Style.action("to sell it"))));
        return entries;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return lore(List.of("<gray>Feeding: <white>1 ⛃ <gray>= <white>" + WispManager.XP_PER_COIN + " <gray>pet XP"));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        String problem = switch (index) {
            case TOGGLE -> wisps.toggle(player, pet);
            case FEED -> wisps.feed(player, pet);
            case SELL -> wisps.sell(player, pet);
            default -> null;
        };
        if (problem != null) {
            TextUtils.error(player, problem);
            render(player);
            return;
        }
        // A sold pet has nothing left to show, so back to the wisp
        if (index == SELL) wisp.open(player);
        else render(player);
    }

    @Override
    protected void back(Player player) {
        wisp.open(player);
    }
}
