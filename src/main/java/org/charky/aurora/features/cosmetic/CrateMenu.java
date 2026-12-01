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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

// One Cosmetic Crate: the Open button with the price and each rarity's chance, then
// every cosmetic it can give, rarest last, and which are owned. Opening spins the
// button through the prizes for a moment before it shows what was won
public class CrateMenu extends PagedMenu {
    private static final int SPIN_STEPS = 14;

    private final Plugin plugin;
    private final CosmeticCrate crates;
    private final String crateId;
    private final Runnable back;
    private ItemStack spinning;
    private boolean busy;

    public CrateMenu(Plugin plugin, CosmeticCrate crates, String crateId, DataRegistry registry, Runnable back) {
        super(registry, "Cosmetic Crate");
        this.plugin = plugin;
        this.crates = crates;
        this.crateId = crateId;
        this.back = back;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        CosmeticCrate.Crate crate = crates.crate(crateId);
        List<ItemStack> items = new ArrayList<>();
        if (crate == null) return items;
        CosmeticCrate.Wallet wallet = crates.wallet(crate.currency());
        if (spinning != null) {
            items.add(spinning);
        } else {
            List<String> lore = new ArrayList<>(List.of("<gray>" + crate.description(),
                    "<gray>Already owned: <aqua>" + crate.refund() + "%</aqua> of the price back.", ""));
            for (String rarity : CosmeticCrate.RARITIES) {
                if (crate.of(rarity).isEmpty()) continue;
                lore.add(CosmeticCrate.colourOf(rarity) + title(rarity) + " <gray>" + String.format("%.1f", crate.chance(rarity)) + "%");
            }
            lore.add("");
            lore.add("<gray>Price: " + wallet.name() + " " + crate.price());
            lore.add("<action><b>CLICK</b> <gray>to open");
            items.add(button(crate.icon(), crate.name(), lore));
        }
        List<CosmeticCrate.Prize> prizes = new ArrayList<>(crate.prizes());
        prizes.sort(Comparator.comparingInt(prize -> CosmeticCrate.RARITIES.indexOf(prize.rarity())));
        for (CosmeticCrate.Prize prize : prizes) {
            boolean owned = crates.owns(player, prize);
            ItemStack item = new ItemStack(prize.icon());
            item.editMeta(meta -> {
                meta.displayName(TextUtils.parse("<!italic>").append(prize.component()));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                meta.lore(List.of(TextUtils.parse("<!italic>" + prize.colour() + title(prize.rarity()) + " <gray>" + prize.kind()),
                        TextUtils.parse(prize.isBooster() ? "<!italic><dark_gray>Booster, turn it on in /a"
                                : owned ? "<!italic><green>Owned" : "<!italic><dark_gray>Not owned")));
                if (owned) meta.setEnchantmentGlintOverride(true);
            });
            items.add(item);
        }
        return items;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        CosmeticCrate.Crate crate = crates.crate(crateId);
        if (crate == null) return List.of();
        CosmeticCrate.Wallet wallet = crates.wallet(crate.currency());
        return List.of(TextUtils.parse("<!italic><gray>Cosmetics only this crate gives."),
                TextUtils.parse("<!italic><gray>Owned: <white>" + crates.owned(player, crate) + "/" + CosmeticCrate.cosmeticCount(crate)),
                TextUtils.parse("<!italic><gray>Your " + wallet.name() + "<gray>: <white>" + wallet.balance(player)));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index != 0 || busy) return;
        StringBuilder problem = new StringBuilder();
        CosmeticCrate.Result result = crates.open(player, crateId, problem);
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
        CosmeticCrate.Crate crate = crates.crate(crateId);
        List<CosmeticCrate.Prize> prizes = crate == null ? List.of() : crate.prizes();
        if (step < SPIN_STEPS && !prizes.isEmpty()) {
            spinning = icon(prizes.get(ThreadLocalRandom.current().nextInt(prizes.size())));
            render(player);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1f + step * 0.05f);
            Bukkit.getScheduler().runTaskLater(plugin, () -> spin(player, result, step + 1), 2L + step / 4);
            return;
        }
        spinning = icon(result.prize());
        render(player);
        reveal(player, result, crate == null ? "" : crates.wallet(crate.currency()).name());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            spinning = null;
            busy = false;
            if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder(false) == this) render(player);
        }, 40L);
    }

    private static void reveal(Player player, CosmeticCrate.Result result, String currency) {
        CosmeticCrate.Prize prize = result.prize();
        boolean rare = prize.rarity().equals("legendary") || prize.rarity().equals("epic");
        player.showTitle(Title.title(TextUtils.parse(prize.colour() + "<b>" + title(prize.rarity()).toUpperCase()),
                prize.component(), Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1800), Duration.ofMillis(400))));
        player.playSound(player.getLocation(), rare ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        if (result.refunded() > 0) {
            player.sendMessage(TextUtils.parse("<gray>You already had ").append(prize.component())
                    .append(TextUtils.parse("<gray>, " + result.refunded() + " " + currency + " <gray>back")));
        } else {
            player.sendMessage(TextUtils.parse("<green>You won " + prize.colour() + title(prize.rarity()) + " <gray>")
                    .append(prize.component()).append(TextUtils.parse(prize.isBooster()
                            ? " <gray>- turn it on in /a Boosters" : " <gray>- wear it in /customise")));
        }
    }

    private static ItemStack icon(CosmeticCrate.Prize prize) {
        ItemStack item = new ItemStack(prize.icon());
        item.editMeta(meta -> meta.displayName(TextUtils.parse("<!italic>").append(prize.component())));
        return item;
    }

    static String title(String rarity) {
        return Character.toUpperCase(rarity.charAt(0)) + rarity.substring(1);
    }

    @Override
    protected void back(Player player) {
        back.run();
    }
}
