package org.charky.aurora.features.booster;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.database.BoosterStore;
import org.charky.aurora.core.models.BoosterModel;
import org.charky.aurora.features.metrics.Metrics;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

// Boosters (boosters.csv): a player owns them, from the Cosmetic Crates and every 10th
// level, and turns one on from /a Boosters. A personal one adds its amount to the
// player's own boost (% more XP, Coins or Essence, % faster mining for Haste, or Fortune) and only counts down
// while they are online. A global one multiplies that stat for everyone online, like an
// Aurora Storm, with a boss bar that names who turned it on. One booster a stat a scope:
// turning on another of the same makes it last longer, never stronger than the best of
// the two. Everything is loaded at start and changed on the main thread
public class Boosters implements Listener {
    public static final List<String> STATS = List.of("xp", "coins", "fortune", "essence", "haste");
    // How often the personal timers are written, they are written on quit as well
    private static final int SAVE_EVERY_SECONDS = 30;

    // A player's own booster that is on
    public record Personal(double amount, long remainingMs) {
    }

    // A global booster that is on, until endsAt (epoch ms)
    public record Global(double amount, long endsAt, String activator) {
        boolean on() {
            return System.currentTimeMillis() < endsAt;
        }
    }

    private final Plugin plugin;
    private final DataRegistry registry;
    private final BoosterStore store;
    // Players boosters leave alone, those in the Gauntlet: no boss bar, no personal countdown
    private final Predicate<Player> outside;
    private final Map<UUID, Map<String, Integer>> owned;
    private final Map<UUID, Map<String, Personal>> personal;
    private final Map<String, Global> global;
    private final Map<String, BossBar> bars = new HashMap<>();
    // Called each second for a player with a personal booster on, so the sidebar counts down
    private java.util.function.Consumer<Player> onTick = player -> {};
    private int seconds;

    public Boosters(Plugin plugin, DataRegistry registry, BoosterStore store, Predicate<Player> outside) {
        this.plugin = plugin;
        this.registry = registry;
        this.store = store;
        this.outside = outside;
        this.owned = store.loadOwned();
        this.personal = store.loadPersonal();
        this.global = store.loadGlobal();
    }

    public void setOnTick(java.util.function.Consumer<Player> onTick) {
        this.onTick = onTick;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    // ---- What the game reads ----

    // What a player's own booster adds to a stat: % for xp, coins and essence, Fortune for fortune
    public double personal(UUID uuid, String stat) {
        Personal on = personal.getOrDefault(uuid, Map.of()).get(stat);
        return on == null || on.remainingMs() <= 0 ? 0 : on.amount();
    }

    // How many times faster a player mines with Haste on, personal (% faster) and
    // global (a multiplier) together. 1 for none
    public double haste(UUID uuid) {
        return (1 + personal(uuid, "haste") / 100) * multiplier("haste");
    }

    // What a global booster multiplies a stat by, 1 when none is on
    public double multiplier(String stat) {
        Global on = global.get(stat);
        return on != null && on.on() ? on.amount() : 1.0;
    }

    // The sidebar's Event line for the global boosters on, null for none
    public String event() {
        List<String> on = new ArrayList<>();
        for (String stat : STATS) if (multiplier(stat) > 1) on.add("x" + number(multiplier(stat)) + " " + label(stat));
        return on.isEmpty() ? null : String.join(" ", on);
    }

    // One line a personal booster on, for the sidebar
    public List<String> lines(UUID uuid) {
        List<String> lines = new ArrayList<>();
        Map<String, Personal> mine = personal.getOrDefault(uuid, Map.of());
        for (String stat : STATS) {
            Personal on = mine.get(stat);
            if (on == null || on.remainingMs() <= 0) continue;
            lines.add("<#FFE14D>⚡ <white>" + effect(stat, on.amount(), false) + " <gray>" + clock(on.remainingMs()));
        }
        return lines;
    }

    public BoosterModel model(String id) {
        return registry.getBooster(id);
    }

    public Map<String, Integer> owned(UUID uuid) {
        return Map.copyOf(owned.getOrDefault(uuid, Map.of()));
    }

    public Map<String, Personal> active(UUID uuid) {
        return Map.copyOf(personal.getOrDefault(uuid, Map.of()));
    }

    public Map<String, Global> globals() {
        Map<String, Global> on = new LinkedHashMap<>();
        for (String stat : STATS) {
            Global each = global.get(stat);
            if (each != null && each.on()) on.put(stat, each);
        }
        return on;
    }

    // ---- Getting and using them ----

    public void give(Player player, String id, int count) {
        if (registry.getBooster(id) == null || count <= 0) return;
        UUID uuid = player.getUniqueId();
        int now = owned.computeIfAbsent(uuid, k -> new HashMap<>()).merge(id, count, Integer::sum);
        store.saveOwned(uuid, id, now);
    }

    // A random personal booster, for a level milestone. Its name, null when there are none
    public String giveRandomPersonal(Player player) {
        List<String> ids = registry.getBoosters().entrySet().stream()
                .filter(entry -> !entry.getValue().global()).map(Map.Entry::getKey).toList();
        if (ids.isEmpty()) return null;
        String id = ids.get(ThreadLocalRandom.current().nextInt(ids.size()));
        give(player, id, 1);
        return registry.getBooster(id).name;
    }

    // Turns one on. Null when it worked, otherwise why not
    public String activate(Player player, String id) {
        BoosterModel booster = registry.getBooster(id);
        UUID uuid = player.getUniqueId();
        Map<String, Integer> mine = owned.getOrDefault(uuid, Map.of());
        if (booster == null || mine.getOrDefault(id, 0) <= 0) return "You don't have that booster";

        int left = mine.get(id) - 1;
        if (left <= 0) mine.remove(id);
        else mine.put(id, left);
        store.saveOwned(uuid, id, left);

        long length = booster.minutes * 60_000L;
        if (booster.global()) {
            Global was = global.get(booster.stat);
            boolean running = was != null && was.on();
            Global now = new Global(running ? Math.max(was.amount(), booster.amount) : booster.amount,
                    (running ? was.endsAt() : System.currentTimeMillis()) + length, player.getName());
            global.put(booster.stat, now);
            store.saveGlobal(booster.stat, now);
            announce(player, booster, running);
        } else {
            Map<String, Personal> on = personal.computeIfAbsent(uuid, k -> new HashMap<>());
            Personal was = on.get(booster.stat);
            boolean running = was != null && was.remainingMs() > 0;
            on.put(booster.stat, new Personal(running ? Math.max(was.amount(), booster.amount) : booster.amount,
                    (running ? was.remainingMs() : 0) + length));
            store.savePersonal(uuid, on);
            TextUtils.send(player, "<#FFE14D><b>BOOSTER ON!</b> <white>" + effect(booster.stat, booster.amount, false)
                    + " <gray>for " + booster.minutes + " minutes" + (running ? " more" : "") + ".");
            Sounds.SUCCESS.play(player);
            onTick.accept(player);
        }
        Metrics.event(player, "booster_on", Metrics.kv("booster", id, "scope", booster.scope, "stat", booster.stat));
        return null;
    }

    private void announce(Player activator, BoosterModel booster, boolean extended) {
        String effect = effect(booster.stat, booster.amount, true);
        for (Player player : Bukkit.getOnlinePlayers()) {
            TextUtils.send(player, "<gradient:#FFE14D:#FFB84D><b>GLOBAL BOOSTER</b></gradient> <white>" + activator.getName()
                    + " <gray>" + (extended ? "added " + booster.minutes + " minutes to" : "turned on")
                    + " <white>" + effect + " <gray>for everyone" + (extended ? "!" : " for " + booster.minutes + " minutes!"));
            if (outside.test(player)) continue;
            player.showTitle(Title.title(TextUtils.parse("<gradient:#FFE14D:#FFB84D><b>" + effect.toUpperCase()),
                    TextUtils.parse("<gray>thanks to <white>" + activator.getName()),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(2), Duration.ofMillis(700))));
            Sounds.RARE.play(player);
        }
    }

    // ---- Every second ----

    private void tick() {
        seconds++;
        boolean save = seconds % SAVE_EVERY_SECONDS == 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            Map<String, Personal> on = personal.get(player.getUniqueId());
            if (on != null && !on.isEmpty() && !outside.test(player)) countDown(player, on, save);
            showBars(player);
        }
        for (String stat : STATS) {
            Global each = global.get(stat);
            if (each == null || each.on()) continue;
            global.remove(stat);
            BossBar bar = bars.remove(stat);
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (bar != null) player.hideBossBar(bar);
                TextUtils.send(player, "<gray>The global " + label(stat) + " booster has run out.");
            }
        }
    }

    private void countDown(Player player, Map<String, Personal> on, boolean save) {
        List<String> ended = new ArrayList<>();
        for (Map.Entry<String, Personal> entry : on.entrySet()) {
            long left = entry.getValue().remainingMs() - 1000;
            if (left <= 0) ended.add(entry.getKey());
            else entry.setValue(new Personal(entry.getValue().amount(), left));
        }
        for (String stat : ended) {
            on.remove(stat);
            TextUtils.send(player, "<gray>Your " + label(stat) + " booster has run out.");
            Sounds.DENY.play(player);
        }
        if (save || !ended.isEmpty()) store.savePersonal(player.getUniqueId(), on);
        onTick.accept(player);
    }

    private void showBars(Player player) {
        for (Map.Entry<String, Global> entry : globals().entrySet()) {
            String stat = entry.getKey();
            Global on = entry.getValue();
            BossBar bar = bars.computeIfAbsent(stat, k -> BossBar.bossBar(Component.empty(), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS));
            long left = on.endsAt() - System.currentTimeMillis();
            bar.name(TextUtils.parse("<gradient:#FFE14D:#FFB84D><b>⚡ " + effect(stat, on.amount(), true).toUpperCase()
                    + "</b></gradient> <dark_gray>| <gray>" + clock(left) + " <dark_gray>| <gray>by <white>" + on.activator()));
            BoosterModel longest = longest(stat);
            bar.progress((float) Math.clamp((double) left / Math.max(1, longest == null ? left : longest.minutes * 60_000L), 0, 1));
            if (outside.test(player)) player.hideBossBar(bar);
            else player.showBossBar(bar);
        }
    }

    // The longest global booster of a stat, so a bar starts full
    private BoosterModel longest(String stat) {
        BoosterModel best = null;
        for (BoosterModel booster : registry.getBoosters().values()) {
            if (booster.global() && booster.stat.equals(stat) && (best == null || booster.minutes > best.minutes)) best = booster;
        }
        return best;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Map<String, Personal> on = personal.get(uuid);
        if (on != null) store.savePersonal(uuid, on);
    }

    // On shutdown, everyone's timers as they stand
    public void saveAll() {
        personal.forEach(store::savePersonal);
    }

    // ---- Text ----

    public static String label(String stat) {
        return switch (stat) {
            case "xp" -> "XP";
            case "coins" -> "Coins";
            case "fortune" -> "Fortune";
            case "essence" -> "Essence";
            case "haste" -> "Haste";
            default -> stat;
        };
    }

    // "+100% XP", "+1 Fortune", or for a global one "x2 XP"
    public static String effect(String stat, double amount, boolean global) {
        if (global) return "x" + number(amount) + " " + label(stat);
        return "+" + number(amount) + (stat.equals("fortune") ? " " : "% ") + label(stat);
    }

    public static String effect(BoosterModel booster) {
        return effect(booster.stat, booster.amount, booster.global());
    }

    static String number(double amount) {
        return amount == Math.floor(amount) ? String.valueOf((long) amount) : String.valueOf(amount);
    }

    public static String clock(long ms) {
        long secs = Math.max(0, ms / 1000);
        return secs / 60 + ":" + String.format("%02d", secs % 60);
    }
}
