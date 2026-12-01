package org.charky.aurora.features.event;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.util.TextUtils;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

// The Aurora Storm, the server's event: every so often the sky over the main game goes
// dark and fills with aurora lights for a few minutes. While it lasts, mining and kills
// pay MULTIPLIER times the XP and Coins, and mobs wake from mined blocks STORM_MOBS
// times as often. A boss bar counts it down and the sidebar's Event line names it
public class AuroraStorms {
    // A storm every 40 to 60 minutes, lasting 5
    static final long MIN_GAP_TICKS = 40 * 60 * 20L;
    static final long MAX_GAP_TICKS = 60 * 60 * 20L;
    static final long LENGTH_MS = 5 * 60 * 1000L;
    public static final double MULTIPLIER = 2.0;
    public static final double STORM_MOBS = 3.0;
    private static final List<Color> LIGHTS = List.of(Color.fromRGB(0x7F7FD5), Color.fromRGB(0x91EAE4),
            Color.fromRGB(0x86E3CE), Color.fromRGB(0xB388EB));

    private final Plugin plugin;
    // Players a storm leaves alone, those in the Gauntlet
    private final Predicate<Player> outside;
    private final BossBar bar = BossBar.bossBar(TextUtils.parse(""), 1f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
    private long endsAt;
    // What happens as a storm passes: the Storm bosses (MiningMobs.stormEnded)
    private Runnable onEnd = () -> {};

    public void setOnEnd(Runnable onEnd) {
        this.onEnd = onEnd;
    }

    public AuroraStorms(Plugin plugin, Predicate<Player> outside) {
        this.plugin = plugin;
        this.outside = outside;
    }

    public void start() {
        schedule();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private void schedule() {
        long gap = ThreadLocalRandom.current().nextLong(MIN_GAP_TICKS, MAX_GAP_TICKS + 1);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            begin();
            schedule();
        }, gap);
    }

    public boolean active() {
        return System.currentTimeMillis() < endsAt;
    }

    // What mining and kills are multiplied by right now
    public double multiplier() {
        return active() ? MULTIPLIER : 1.0;
    }

    // The sidebar's Event line, null when nothing is on
    public String event() {
        return active() ? "Aurora Storm" : null;
    }

    public void begin() {
        if (active() || Bukkit.getOnlinePlayers().isEmpty()) return;
        endsAt = System.currentTimeMillis() + LENGTH_MS;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (outside.test(player)) continue;
            player.showTitle(Title.title(TextUtils.parse("<gradient:#7F7FD5:#91EAE4><b>AURORA STORM"),
                    TextUtils.parse("<white>x2 XP and Coins <dark_gray>| <gray>mobs wake from the rock"),
                    Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(3), Duration.ofSeconds(1))));
            TextUtils.send(player, "<gradient:#7F7FD5:#91EAE4><b>AURORA STORM</b></gradient> <gray>for 5 minutes: <white>x2 XP and Coins<gray>, three times the mining mobs!");
            Sounds.RARE.play(player);
        }
    }

    private void tick() {
        if (!active()) {
            if (endsAt > 0) end();
            return;
        }
        long left = endsAt - System.currentTimeMillis();
        bar.name(TextUtils.parse("<gradient:#7F7FD5:#91EAE4><b>⚡ AURORA STORM</b></gradient> <white>x2 XP & Coins <dark_gray>| <gray>"
                + left / 60_000 + ":" + String.format("%02d", left / 1000 % 60)));
        bar.progress((float) Math.clamp((double) left / LENGTH_MS, 0, 1));
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (outside.test(player)) {
                player.hideBossBar(bar);
                player.resetPlayerTime();
                continue;
            }
            player.showBossBar(bar);
            player.setPlayerTime(18_000, false);
            // Curtains of light high above, drifting
            Location at = player.getLocation();
            for (int i = 0; i < 12; i++) {
                Color colour = LIGHTS.get(random.nextInt(LIGHTS.size()));
                Location light = at.clone().add(random.nextDouble(-24, 24), random.nextDouble(14, 22), random.nextDouble(-24, 24));
                player.spawnParticle(Particle.DUST, light, 6, 0.4, 2.0, 0.4, 0, new Particle.DustOptions(colour, 3f));
            }
        }
    }

    // Ends the storm now: the next tick sees it over and ends it (onEnd included)
    public void stop() {
        if (active()) endsAt = System.currentTimeMillis();
        tick();
    }

    private void end() {
        endsAt = 0;
        onEnd.run();
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.hideBossBar(bar);
            player.resetPlayerTime();
            if (!outside.test(player)) TextUtils.send(player, "<gray>The Aurora Storm has passed.");
        }
    }
}
