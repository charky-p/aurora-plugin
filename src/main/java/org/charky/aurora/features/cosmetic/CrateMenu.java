package org.charky.aurora.features.cosmetic;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

// The Cosmetic Crate in /customise: the Open button with the price and each rarity's
// chance, then every cosmetic it can give, rarest last, and which are owned. Opening
// spins the button through the prizes for a moment before it shows what was won
public class CrateMenu extends PagedMenu {
    private static final int SPIN_STEPS = 14;

    private final Plugin plugin;
    private final CosmeticCrate crate;
    private final PlayerManager players;
    private final Runnable back;
    private ItemStack spinning;
    private boolean busy;

    public CrateMenu(Plugin plugin, CosmeticCrate crate, PlayerManager players, DataRegistry registry, Runnable back) {
        super(registry, "Cosmetic Crate");
        this.plugin = plugin;
        this.crate = crate;
        this.players = players;
        this.back = back;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        CosmeticCrate.Pool pool = crate.pool();
        List<ItemStack> items = new ArrayList<>();
        if (spinning != null) {
            items.add(spinning);
        } else {
            List<String> lore = new ArrayList<>(List.of("<gray>One random cosmetic from below.",
                    "<gray>Already owned: <aqua>" + pool.refund() + "%</aqua> of the price back.", ""));
            for (String rarity : CosmeticCrate.RARITIES) {
                if (pool.of(rarity).isEmpty()) continue;
                lore.add(colour(rarity) + title(rarity) + " <gray>" + String.format("%.1f", pool.chance(rarity)) + "%");
            }
            lore.add("");
            lore.add("<gray>Price: <light_purple>" + pool.price() + " Essence");
            lore.add("<yellow>Click to open");
            items.add(button(Material.ENDER_CHEST, "<gold><b>Open a Crate", lore));
        }
        List<CosmeticCrate.Prize> prizes = new ArrayList<>(pool.prizes());
        prizes.sort(Comparator.comparingInt(prize -> CosmeticCrate.RARITIES.indexOf(prize.rarity())));
        for (CosmeticCrate.Prize prize : prizes) {
            boolean owned = crate.owns(player, prize);
            ItemStack item = new ItemStack(prize.cosmetic().icon());
            item.editMeta(meta -> {
                meta.displayName(TextUtils.parse("<!italic>").append(prize.cosmetic().component()));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                meta.lore(List.of(TextUtils.parse("<!italic>" + prize.colour() + title(prize.rarity()) + " <gray>"
                                + prize.cosmetic().type().title()),
                        TextUtils.parse(owned ? "<!italic><green>Owned" : "<!italic><dark_gray>Not owned")));
                if (owned) meta.setEnchantmentGlintOverride(true);
            });
            items.add(item);
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        PlayerData data = players.get(player);
        return List.of(TextUtils.parse("<!italic><gray>Cosmetics only the crate gives."),
                TextUtils.parse("<!italic><gray>Your Essence: <light_purple>" + (data == null ? 0 : data.getEssence())));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index != 0 || busy) return;
        StringBuilder problem = new StringBuilder();
        CosmeticCrate.Result result = crate.open(player, problem);
        if (result == null) {
            TextUtils.error(player, problem.toString());
            return;
        }
        busy = true;
        spin(player, result, 0);
    }

    // The button flicks through prizes, slowing down, then lands on what was won
    private void spin(Player player, CosmeticCrate.Result result, int step) {
        if (!player.isOnline()) return;
        List<CosmeticCrate.Prize> prizes = crate.pool().prizes();
        if (step < SPIN_STEPS && !prizes.isEmpty()) {
            CosmeticCrate.Prize shown = prizes.get(ThreadLocalRandom.current().nextInt(prizes.size()));
            spinning = icon(shown);
            render(player);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1f + step * 0.05f);
            Bukkit.getScheduler().runTaskLater(plugin, () -> spin(player, result, step + 1), 2L + step / 4);
            return;
        }
        spinning = icon(result.prize());
        render(player);
        reveal(player, result);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            spinning = null;
            busy = false;
            if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder(false) == this) render(player);
        }, 40L);
    }

    private static void reveal(Player player, CosmeticCrate.Result result) {
        CosmeticCrate.Prize prize = result.prize();
        boolean rare = prize.rarity().equals("legendary") || prize.rarity().equals("epic");
        player.showTitle(Title.title(TextUtils.parse(prize.colour() + "<b>" + title(prize.rarity()).toUpperCase()),
                prize.cosmetic().component(), Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1800), Duration.ofMillis(400))));
        player.playSound(player.getLocation(), rare ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        if (result.refunded() > 0) {
            player.sendMessage(TextUtils.parse("<gray>You already had ").append(prize.cosmetic().component())
                    .append(TextUtils.parse("<gray>, <light_purple>" + result.refunded() + " Essence <gray>back")));
        } else {
            player.sendMessage(TextUtils.parse("<green>You won " + prize.colour() + title(prize.rarity()) + " <gray>")
                    .append(prize.cosmetic().component()).append(TextUtils.parse(" <gray>- wear it in /customise")));
        }
    }

    private static ItemStack icon(CosmeticCrate.Prize prize) {
        ItemStack item = new ItemStack(prize.cosmetic().icon());
        item.editMeta(meta -> meta.displayName(TextUtils.parse("<!italic>").append(prize.cosmetic().component())));
        return item;
    }

    private static String colour(String rarity) {
        return new CosmeticCrate.Prize(null, rarity).colour();
    }

    private static String title(String rarity) {
        return Character.toUpperCase(rarity.charAt(0)) + rarity.substring(1);
    }

    @Override
    protected void back(Player player) {
        back.run();
    }
}
