package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Charm;
import org.charky.aurora.features.gauntlet.GauntletRun.Member;

import java.util.List;
import java.util.UUID;

// What Cores buy past the forge's early levels, for the middle and late game:
//   run charms (charms.csv): bought before a run from charm_unlock_floor (or any
//     prestige), each waits for the next run and is used up when it starts: a rare or
//     epic boon to start with, more Shards, another Second Wind
//   Core infusion: a permanent level on a piece of gear, up to infusion_max, level n
//     costing infusion_cores_step x n Cores. A weapon's levels add infusion_weapon
//     percent damage while it is held, every armour piece's and the shield's take
//     infusion_armor percent off the hits taken. Runs only, never PvP
final class GauntletCores {
    private final GauntletManager manager;
    private final GauntletRuns runs;
    private final GauntletBonuses bonuses;

    GauntletCores(GauntletManager manager, GauntletRuns runs, GauntletBonuses bonuses) {
        this.manager = manager;
        this.runs = runs;
        this.bonuses = bonuses;
        manager.addBonusSource(this::bonus);
    }

    private GauntletData data() {
        return manager.data();
    }

    // ---- Run charms ----

    boolean charmsUnlocked(GauntletProfile profile) {
        return profile.best >= data().setting("charm_unlock_floor", 30) || profile.stat(GauntletPrestige.STAT) > 0;
    }

    // Pays for a charm, kept for the next run. Null if it worked, otherwise why not
    String buyCharm(Player player, String charmId) {
        Charm charm = data().extras().charms().get(charmId);
        if (charm == null) return "There is no such charm";
        GauntletProfile profile = manager.profile(player);
        if (!charmsUnlocked(profile)) return "Charms open up at floor " + (int) data().setting("charm_unlock_floor", 30);
        if (runs.inRun(player)) return "Charms are bought before a run";
        if (profile.charms.contains(charmId)) return "It is already waiting for your next run";
        String unpaid = profile.pay(0, charm.cores());
        if (unpaid != null) return unpaid;
        UUID uuid = player.getUniqueId();
        manager.saveOwned(uuid, GauntletProfile.CHARM, charmId, 1);
        manager.save(uuid);
        Metrics.event(player, "gauntlet_charm_buy", "gauntlet", Metrics.kv("charm", charmId, "cores", charm.cores()));
        player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
        TextUtils.send(player, "<light_purple>" + charm.name() + " <gray>is ready for your next run");
        manager.refreshBoard(player);
        return null;
    }

    // The run starts: every charm waiting goes into it and is used up
    void applyCharms(Player player, Member member) {
        GauntletProfile profile = manager.profile(player);
        for (String id : List.copyOf(profile.charms)) {
            Charm charm = data().extras().charms().get(id);
            manager.removeOwned(player.getUniqueId(), GauntletProfile.CHARM, id);
            if (charm == null) continue;
            member.charms.add(id);
            switch (charm.kind()) {
                case "rare_boon", "epic_boon" -> {
                    String rarity = charm.kind().equals("rare_boon") ? "rare" : "epic";
                    List<String> picked = bonuses.pickBoons(member, 1, rarity);
                    if (!picked.isEmpty()) runs.giveBoon(player, member, picked.getFirst());
                }
                case "shards" -> member.charmShards += charm.amount();
                case "revive" -> member.revives += (int) charm.amount();
                default -> { }
            }
            TextUtils.send(player, "<light_purple><b>CHARM</b> <white>" + charm.name() + " <gray>" + charm.description());
        }
    }

    // ---- Core infusion ----

    int infusion(GauntletProfile profile, String gearId) {
        return profile.infusions.getOrDefault(gearId, 0);
    }

    int infusionCost(int nextLevel) {
        return (int) Math.round(data().setting("infusion_cores_step", 5) * nextLevel);
    }

    int infusionMax() {
        return (int) data().setting("infusion_max", 10);
    }

    // A piece of gear's next infusion level. Null if it worked, otherwise why not
    String infuse(Player player, String gearId) {
        GauntletData.Gear gear = data().gear().get(gearId);
        if (gear == null) return "There is no such gear";
        GauntletProfile profile = manager.profile(player);
        if (!profile.owns(gearId)) return "Unlock it in the forge first";
        if (runs.inRun(player)) return "Gear can't be infused during a run";
        int next = infusion(profile, gearId) + 1;
        if (next > infusionMax()) return gear.name() + " is fully infused";
        String unpaid = profile.pay(0, infusionCost(next));
        if (unpaid != null) return unpaid;
        UUID uuid = player.getUniqueId();
        manager.saveOwned(uuid, GauntletProfile.INFUSION, gearId, next);
        manager.save(uuid);
        Metrics.event(player, "gauntlet_infuse", "gauntlet", Metrics.kv("gear", gearId, "level", next, "cores", infusionCost(next)));
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 1.4f);
        TextUtils.send(player, "<light_purple>" + gear.name() + " <gray>infused to level <white>" + next);
        manager.refreshBoard(player);
        return null;
    }

    static boolean defensive(GauntletData.Gear gear) {
        return gear.armor() || gear.kind().equals("shield");
    }

    // A weapon's infusion while held adds damage; armour and the shield take damage off
    private double bonus(Player player, String stat) {
        GauntletProfile profile = manager.profile(player);
        if (profile.infusions.isEmpty()) return 0;
        if (stat.equals("damage")) {
            String held = GauntletGear.gearId(player.getInventory().getItemInMainHand());
            GauntletData.Gear gear = held == null ? null : data().gear().get(held);
            return gear == null || defensive(gear) ? 0 : infusion(profile, held) * data().setting("infusion_weapon", 1);
        }
        if (stat.equals("guard")) {
            double total = 0;
            for (GauntletData.Gear gear : data().gear().values()) {
                if (defensive(gear)) total += infusion(profile, gear.id()) * data().setting("infusion_armor", 0.5);
            }
            return total;
        }
        return 0;
    }
}
