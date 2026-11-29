package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.charky.aurora.common.util.TextUtils;

import java.util.Map;

// Prestige: once the best floor reaches prestige_floor, a player can start the tower
// over: every piece of gear goes back to the level it is unlocked at, and the best
// floor (and so the checkpoints and the level cap) back to 0. Talents, pets, relics,
// ability ranks, cosmetics, Shards and Cores stay, and milestones already paid are not
// paid again. Each prestige, up to prestige_max, gives prestige_shards percent more
// Shards and prestige_damage percent more damage in runs (never PvP), a star by the
// name on the Gauntlet's boards, and at 1, 3, 5 and 10 a cosmetic
final class GauntletPrestige {
    // The gauntlet_stats row that holds a player's prestige
    static final String STAT = "prestige";
    // The cosmetic each prestige gives
    private static final Map<Integer, String> COSMETICS = Map.of(
            1, "suffix_reborn",
            3, "trail_rebirth",
            5, "suffix_starborn",
            10, "suffix_tower_eternal");

    private final GauntletManager manager;

    GauntletPrestige(GauntletManager manager) {
        this.manager = manager;
        manager.addBonusSource(this::bonus);
    }

    private GauntletData data() {
        return manager.data();
    }

    // Only runs ask (and banking a run, just after the player has left it)
    private double bonus(Player player, String stat) {
        int prestige = manager.profile(player).stat(STAT);
        return switch (stat) {
            case "shards" -> prestige * data().setting("prestige_shards", 10);
            case "damage" -> prestige * data().setting("prestige_damage", 5);
            default -> 0;
        };
    }

    static String cosmeticAt(int prestige) {
        return COSMETICS.get(prestige);
    }

    // The stars shown before a name: one a prestige, as a number past five
    static String stars(GauntletProfile profile) {
        int prestige = profile.stat(STAT);
        if (prestige <= 0) return "";
        return "<gold>" + (prestige <= 5 ? "✦".repeat(prestige) : "✦" + prestige) + " ";
    }

    // Why the player can't prestige, null when they can
    String blocker(Player player) {
        GauntletProfile profile = manager.profile(player);
        int max = (int) data().setting("prestige_max", 10);
        if (profile.stat(STAT) >= max) return "You are at the highest prestige";
        int floor = (int) data().setting("prestige_floor", 50);
        if (profile.best < floor) return "Reach floor " + floor + " first (best " + profile.best + ")";
        if (manager.inRun(player)) return "Not during a run";
        return null;
    }

    // Starts the tower over a prestige higher. Null if it worked, otherwise why not
    String prestige(Player player) {
        String blocker = blocker(player);
        if (blocker != null) return blocker;
        GauntletProfile profile = manager.profile(player);
        int next = profile.stat(STAT) + 1;
        for (String gearId : profile.gear.keySet()) {
            GauntletData.Gear gear = data().gear().get(gearId);
            manager.setGearLevel(player.getUniqueId(), gearId, gear == null ? 0 : gear.startLevel());
        }
        profile.best = 0;
        manager.save(player.getUniqueId());
        manager.setStat(player.getUniqueId(), STAT, next);
        Metrics.event(player, "gauntlet_prestige", "gauntlet", Metrics.kv("prestige", next, "best", 0));
        String cosmetic = cosmeticAt(next);
        manager.reward(player, 0, 0, cosmetic);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 0.8f);
        player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.4f, 1.4f);
        TextUtils.send(player, "<gold><b>PRESTIGE " + next + "</b> <gray>The tower starts over. Runs pay <aqua>+"
                + Math.round(next * data().setting("prestige_shards", 10)) + "%</aqua> Shards and you hit <red>+"
                + Math.round(next * data().setting("prestige_damage", 5)) + "%</red> harder"
                + (cosmetic != null ? ", and a new cosmetic is in /customise" : ""));
        manager.announce("<gold>✦ <white>" + player.getName() + " <gray>reached <gold>prestige " + next);
        if (manager.isHere(player)) manager.giveKit(player);
        manager.refreshBoard(player);
        return null;
    }
}
