package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.util.TextUtils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// King of the Hill in the PvP zone (/aurora gauntlet hill): while koth_min_players are in
// the zone, a player standing on the hill alone gains a second a second; nobody gains
// while it is contested. The first to koth_goal wins the round, koth_shards, koth_cores and a
// counted win (the hill board), then after koth_break seconds the next round starts with
// every meter at 0. Everyone in the zone sees the round on their action bar
final class GauntletPvpHill {
    static final String WINS = "koth_wins";

    private final GauntletManager manager;
    private final GauntletPvp pvp;
    private final Map<UUID, Integer> meters = new HashMap<>();
    // Who is being told the round needs more players: only someone standing on the hill
    private final Set<UUID> toldWaiting = new HashSet<>();
    private long breakUntil;

    GauntletPvpHill(Plugin plugin, GauntletManager manager, GauntletPvp pvp) {
        this.manager = manager;
        this.pvp = pvp;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 20L);
    }

    private GauntletData data() {
        return manager.data();
    }

    private void tick() {
        GauntletArena arena = manager.arena();
        if (!arena.hasHill() || arena.lobby() == null) return;
        World world = arena.lobby().getWorld();
        if (world == null) return;
        List<Player> zone = world.getPlayers().stream().filter(pvp::inZone).toList();
        meters.keySet().removeIf(id -> zone.stream().noneMatch(player -> player.getUniqueId().equals(id)));
        if (zone.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now < breakUntil) {
            show(zone, "<gold>King of the Hill <gray>next round in <white>" + (breakUntil - now + 999) / 1000 + "s");
            return;
        }
        List<Player> onHill = zone.stream().filter(player -> arena.inHill(player.getLocation())).toList();
        if (zone.size() < data().setting("koth_min_players", 2)) {
            waiting(zone, onHill);
            return;
        }
        waiting(zone, List.of());
        int goal = (int) data().setting("koth_goal", 60);
        if (onHill.size() == 1) {
            Player king = onHill.getFirst();
            int meter = meters.merge(king.getUniqueId(), 1, Integer::sum);
            king.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, king.getLocation().add(0, 2.2, 0), 3, 0.3, 0.1, 0.3, 0);
            if (meter >= goal) {
                win(king, zone);
                return;
            }
            show(zone, "<gold>King of the Hill <white>" + king.getName() + " <gray>holds it <white>" + meter + "/" + goal);
        } else if (onHill.size() > 1) {
            show(zone, "<gold>King of the Hill <red>contested <gray>(" + onHill.size() + " on the hill)");
        } else {
            Map.Entry<UUID, Integer> best = meters.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
            show(zone, "<gold>King of the Hill <gray>nobody on the hill" + (best == null ? ""
                    : ", best <white>" + GauntletManager.nameOf(best.getKey()) + " " + best.getValue() + "/" + goal));
        }
    }

    private void win(Player king, List<Player> zone) {
        int shards = (int) data().setting("koth_shards", 400);
        int cores = (int) data().setting("koth_cores", 1);
        manager.give(king, shards, cores);
        manager.addStat(king.getUniqueId(), WINS, 1);
        Metrics.event(king, "gauntlet_koth_win", "gauntlet", Metrics.kv("players", zone.size(), "shards", shards, "cores", cores));
        meters.clear();
        breakUntil = System.currentTimeMillis() + (long) (data().setting("koth_break", 60) * 1000);
        king.playSound(king.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f);
        for (Player player : zone) {
            TextUtils.send(player, "<gold><b>KING OF THE HILL</b> <white>" + king.getName() + " <gray>won the round <aqua>+" + shards + " Shards"
                    + (cores > 0 ? " <light_purple>+" + cores + " Core" + (cores == 1 ? "" : "s") : ""));
        }
    }

    // Too few players for a round: said only on the hill, and cleared the moment they step off
    private void waiting(List<Player> zone, List<Player> onHill) {
        for (Player player : zone) {
            if (onHill.contains(player)) {
                toldWaiting.add(player.getUniqueId());
                player.sendActionBar(TextUtils.parse("<gold>King of the Hill <gray>needs <white>"
                        + (int) data().setting("koth_min_players", 2) + "</white> players in the zone"));
            } else if (toldWaiting.remove(player.getUniqueId())) {
                player.sendActionBar(Component.empty());
            }
        }
    }

    private static void show(List<Player> players, String text) {
        for (Player player : players) player.sendActionBar(TextUtils.parse(text));
    }
}
