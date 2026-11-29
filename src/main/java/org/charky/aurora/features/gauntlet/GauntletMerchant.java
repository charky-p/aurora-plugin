package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Ware;
import org.charky.aurora.features.gauntlet.GauntletRun.Member;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// The wandering merchant (merchant.csv): after every merchant_every floor (the boss
// floors), once a player has picked their boon, they get merchant_wares offers to buy
// with the Shards the run has made so far, so whatever they spend is not banked.
// Prices are a percent of what a run makes by that floor (GauntletData.expectedPot),
// less the Haggler talent. In a party the pot is everyone's, so each player can spend
// only their share of it
final class GauntletMerchant {
    // The Haggler talent takes at most this much off
    private static final double MAX_HAGGLE = 50;

    private final GauntletManager manager;
    private final GauntletBonuses bonuses;

    GauntletMerchant(GauntletManager manager, GauntletBonuses bonuses) {
        this.manager = manager;
        this.bonuses = bonuses;
    }

    private GauntletData data() {
        return manager.data();
    }

    // The merchant comes after this floor
    boolean comes(int floor) {
        int every = (int) data().setting("merchant_every", 10);
        return every > 0 && floor % every == 0 && !data().extras().merchant().isEmpty();
    }

    // Fresh offers for a player, picked by weight, none twice. A boon offer names its
    // boon now, one the player could still take. False when there is nothing to offer
    boolean stock(Member member) {
        List<Ware> open = new ArrayList<>(data().extras().merchant().values());
        List<String> wares = new ArrayList<>();
        member.wareBoons.clear();
        member.bought.clear();
        int count = Math.max(1, (int) data().setting("merchant_wares", 4));
        while (wares.size() < count && !open.isEmpty()) {
            Ware ware = pick(open);
            open.remove(ware);
            if (ware.type().equals("boon")) {
                List<String> boon = bonuses.pickBoons(member, 1, ware.arg(0));
                if (boon.isEmpty() || member.wareBoons.containsValue(boon.getFirst())) continue;
                member.wareBoons.put(ware.id(), boon.getFirst());
            }
            wares.add(ware.id());
        }
        member.wares = List.copyOf(wares);
        member.merchant = !wares.isEmpty();
        return member.merchant;
    }

    private static Ware pick(List<Ware> wares) {
        double total = wares.stream().mapToDouble(ware -> Math.max(0.01, ware.weight())).sum();
        double roll = ThreadLocalRandom.current().nextDouble(total);
        for (Ware ware : wares) {
            roll -= Math.max(0.01, ware.weight());
            if (roll < 0) return ware;
        }
        return wares.getLast();
    }

    int price(GauntletRun run, Ware ware, Player player) {
        double haggle = Math.min(MAX_HAGGLE, bonuses.extra(player, "haggle"));
        return Math.max(1, (int) Math.round(data().expectedPot(run.floor) * ware.price() / 100 * (1 - haggle / 100)));
    }

    // What a player can still spend: their share of the pot as it was before anyone
    // spent, less what they spent, and never more than the pot holds
    int allowance(GauntletRun run, Member member) {
        int players = Math.max(1, run.members.size());
        int share = (run.shards + run.merchantSpent) / players - member.spent;
        return Math.max(0, Math.min(run.shards, share));
    }

    List<Ware> wares(Member member) {
        List<Ware> wares = new ArrayList<>();
        for (String id : member.wares) {
            Ware ware = data().extras().merchant().get(id);
            if (ware != null) wares.add(ware);
        }
        return wares;
    }

    // The name a ware is shown with: a boon offer names its boon
    String title(Member member, Ware ware) {
        GauntletData.Boon boon = data().boons().get(member.wareBoons.get(ware.id()));
        return boon == null ? "<white>" + ware.name() : boon.colour() + boon.name();
    }

    String describe(Member member, Ware ware) {
        GauntletData.Boon boon = data().boons().get(member.wareBoons.get(ware.id()));
        return boon == null ? ware.description() : boon.description();
    }

    // Buys a ware for the player. Null if it was bought, otherwise why not
    String buy(GauntletRuns runs, Player player, GauntletRun run, Member member, String wareId) {
        Ware ware = data().extras().merchant().get(wareId);
        if (ware == null || !member.merchant || !member.wares.contains(wareId)) return "The merchant has no such thing";
        if (member.bought.contains(wareId)) return "You bought that already";
        int price = price(run, ware, player);
        if (allowance(run, member) < price) {
            return run.members.size() > 1 ? "That is more than your share of the party's Shards" : "Not enough Shards this run";
        }
        run.shards -= price;
        run.merchantSpent += price;
        member.spent += price;
        member.bought.add(wareId);
        give(runs, player, member, ware);
        Metrics.event(player, "gauntlet_merchant", "gauntlet", Metrics.kv("run", run.id, "floor", run.floor, "ware", wareId,
                "boon", member.wareBoons.getOrDefault(wareId, ""), "price", price, "pot", run.shards));
        player.playSound(player.getLocation(), Sound.ENTITY_WANDERING_TRADER_YES, 0.8f, 1f);
        TextUtils.send(player, "<green>Bought " + title(member, ware) + " <gray>for <aqua>" + price + " Shards");
        return null;
    }

    private void give(GauntletRuns runs, Player player, Member member, Ware ware) {
        switch (ware.type()) {
            case "heal" -> GauntletPlayers.heal(player);
            case "reroll" -> member.rerolls++;
            case "boon" -> runs.giveBoon(player, member, member.wareBoons.get(ware.id()));
            case "item" -> {
                int amount;
                try {
                    amount = Integer.parseInt(ware.arg(1));
                } catch (NumberFormatException e) {
                    amount = 1;
                }
                ItemStack item = GauntletCarePackage.lootItem(ware.arg(0), amount);
                if (item == null) return;
                GauntletGear.markRunItem(item);
                Map<Integer, ItemStack> left = player.getInventory().addItem(item);
                left.values().forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
            }
            default -> { }
        }
    }
}
