package org.charky.aurora.features.board;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

// Floating leaderboards: text displays saved with their world (so deploys carry them),
// placed with /aurora board <kind> and brought up to date every half minute. Each kind
// is registered by the part of the game it ranks: the main game's levels, blocks,
// kills, Essence and playtime, the Gauntlet's floors, PvP, duels and the rest
public class BoardManager {
    private static final long REFRESH_TICKS = 20L * 30;
    private static final double REACH = 8;

    // A kind of board: how it reads now, handed over when ready (it may need the database)
    @FunctionalInterface
    public interface Kind {
        void render(Consumer<Component> then);
    }

    private record Registered(Kind kind, String description) {
    }

    private final NamespacedKey key;
    // Boards placed with /aurora gauntlet board before there was one system for all
    private final NamespacedKey oldGauntletKey;
    private final Map<String, Registered> kinds = new LinkedHashMap<>();
    private BukkitTask task;

    public BoardManager(Plugin plugin) {
        this.key = new NamespacedKey(plugin, "board");
        this.oldGauntletKey = new NamespacedKey(plugin, "gauntlet_board");
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 40L, REFRESH_TICKS);
    }

    public void shutdown() {
        if (task != null) task.cancel();
    }

    public void register(String name, String description, Kind kind) {
        kinds.put(name.toLowerCase(), new Registered(kind, description));
    }

    public List<String> kinds() {
        return new ArrayList<>(kinds.keySet());
    }

    public String description(String kind) {
        Registered registered = kinds.get(kind);
        return registered == null ? "" : registered.description();
    }

    public boolean exists(String kind) {
        return kinds.containsKey(kind.toLowerCase());
    }

    // A board of this kind at the player's eyes, scale 1 for normal size
    public void place(Player player, String kind, float scale) {
        String id = kind.toLowerCase();
        player.getWorld().spawn(player.getEyeLocation(), TextDisplay.class, display -> {
            display.setBillboard(Display.Billboard.CENTER);
            display.setShadowed(true);
            display.setLineWidth(250);
            display.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
            display.setPersistent(true);
            if (scale != 1) {
                Transformation now = display.getTransformation();
                display.setTransformation(new Transformation(now.getTranslation(), now.getLeftRotation(),
                        new Vector3f(scale, scale, scale), now.getRightRotation()));
            }
            display.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
            display.text(Component.text("Loading..."));
        });
        render(id, text -> boards(player.getWorld(), id).forEach(board -> board.text(text)));
    }

    // The nearest board within reach, gone. Its kind, or null without one
    public String removeNearest(Player player) {
        TextDisplay nearest = nearby(player, REACH).stream().findFirst().orElse(null);
        if (nearest == null) return null;
        String kind = kindOf(nearest);
        nearest.remove();
        return kind;
    }

    // Every board of a kind (or every board, for "all") in the player's world. How many went
    public int removeAll(World world, String kind) {
        int removed = 0;
        for (TextDisplay display : world.getEntitiesByClass(TextDisplay.class)) {
            String has = kindOf(display);
            if (has != null && (kind.equals("all") || has.equals(kind))) {
                display.remove();
                removed++;
            }
        }
        return removed;
    }

    // Boards near the player, nearest first
    public List<TextDisplay> nearby(Player player, double reach) {
        Location at = player.getLocation();
        return player.getNearbyEntities(reach, reach, reach).stream()
                .filter(entity -> entity instanceof TextDisplay display && kindOf(display) != null)
                .map(entity -> (TextDisplay) entity)
                .sorted(Comparator.comparingDouble((Entity entity) -> entity.getLocation().distanceSquared(at)))
                .toList();
    }

    public String kindOf(TextDisplay display) {
        String kind = display.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return kind != null ? kind : display.getPersistentDataContainer().get(oldGauntletKey, PersistentDataType.STRING);
    }

    // Every board in every loaded world, each kind worked out once
    public void refresh() {
        Map<String, List<TextDisplay>> byKind = new HashMap<>();
        for (World world : Bukkit.getWorlds()) {
            for (TextDisplay display : world.getEntitiesByClass(TextDisplay.class)) {
                String kind = kindOf(display);
                if (kind != null) byKind.computeIfAbsent(kind, k -> new ArrayList<>()).add(display);
            }
        }
        byKind.forEach((kind, displays) -> render(kind, text -> {
            for (TextDisplay display : displays) if (display.isValid()) display.text(text);
        }));
    }

    private List<TextDisplay> boards(World world, String kind) {
        return world.getEntitiesByClass(TextDisplay.class).stream().filter(display -> kind.equals(kindOf(display))).toList();
    }

    private void render(String kind, Consumer<Component> then) {
        Registered registered = kinds.get(kind);
        if (registered == null) {
            then.accept(Component.text("Unknown board: " + kind));
            return;
        }
        registered.kind().render(then);
    }
}
