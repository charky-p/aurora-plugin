package org.charky.aurora.features.mine;

import net.kyori.adventure.text.format.ShadowColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.charky.aurora.common.util.Box;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.tool.UpgradeZone;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Over every mine, above the middle of its top: "ZONE #3" in big gold letters, and the
// mine's main block turning below. A mine has its zone's number (DataRegistry
// .getMineNumber), the order players reach them in that world, so #1 is the first mine. Like the traders, the displays are never saved with the chunk: a
// check every few seconds puts back any that are missing, and moves any whose mine moved
public class MineHolograms {
    private static final long CHECK_TICKS = 100L;
    // How far over the top of the mine's box the block turns, and the text above it
    private static final double ITEM_RISE = 2.5;
    private static final double TEXT_RISE = 3.6;
    private static final float TITLE_SCALE = 2.5f;
    private static final float ITEM_SCALE = 1.5f;
    // A quarter turn every SPIN_TICKS, eased by the client in between
    private static final int SPIN_TICKS = 10;

    private record Shown(Location at, List<UUID> entities) {
    }

    private final Plugin plugin;
    private final MineManager mines;
    private final DataRegistry registry;
    private final Map<String, Shown> shown = new HashMap<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private int turn;

    public MineHolograms(Plugin plugin, MineManager mines, DataRegistry registry) {
        this.plugin = plugin;
        this.mines = mines;
        this.registry = registry;
    }

    public void start() {
        stop();
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::check, 20L, CHECK_TICKS));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::spin, 20L, SPIN_TICKS));
    }

    public void stop() {
        tasks.forEach(BukkitTask::cancel);
        tasks.clear();
        List.copyOf(shown.keySet()).forEach(this::remove);
    }

    // Every mine with a zone, numbered in zone order, then by name within a zone
    private List<Mine> numbered() {
        List<String> zones = registry.getUpgradeZoneIds();
        List<Mine> ordered = new ArrayList<>();
        for (String name : mines.getMines()) {
            Mine mine = mines.getMine(name);
            if (mine != null && zoneOf(mine) != null) ordered.add(mine);
        }
        ordered.sort(Comparator.<Mine>comparingInt(mine -> zones.indexOf(zoneOf(mine).id()))
                .thenComparing(mine -> mine.getData().getName(), String.CASE_INSENSITIVE_ORDER));
        return ordered;
    }

    private void check() {
        List<Mine> ordered = numbered();
        List<String> names = ordered.stream().map(mine -> mine.getData().getName()).toList();
        // Mines that were removed, or lost their zone
        for (String name : List.copyOf(shown.keySet())) {
            if (!names.contains(name)) remove(name);
        }
        for (int i = 0; i < ordered.size(); i++) {
            Mine mine = ordered.get(i);
            Location at = top(mine.getData().getBox());
            if (at == null || !at.isChunkLoaded()) continue;
            String name = mine.getData().getName();
            Shown current = shown.get(name);
            if (current != null && current.at().equals(at) && alive(current)) continue;
            remove(name);
            shown.put(name, new Shown(at, spawn(at, registry.getMineNumber(zoneOf(mine).id()), mine)));
        }
    }

    private List<UUID> spawn(Location at, int number, Mine mine) {
        World world = at.getWorld();
        List<UUID> spawned = new ArrayList<>();

        TextDisplay title = world.spawn(at.clone().add(0, TEXT_RISE, 0), TextDisplay.class, text -> {
            text.setBillboard(Display.Billboard.CENTER);
            text.setShadowed(true);
            text.setPersistent(false);
            text.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            // Bright gold on a black shadow stands out against the sky
            text.text(TextUtils.parse("<#FFD23F><b>ZONE #" + number).shadowColor(ShadowColor.shadowColor(0, 0, 0, 255)));
            text.setTransformation(scaled(TITLE_SCALE));
        });
        spawned.add(title.getUniqueId());

        MineBlock main = mine.getBlocks().stream().max(Comparator.comparingDouble(MineBlock::percentage)).orElse(null);
        if (main != null && main.material().isItem()) {
            ItemDisplay item = world.spawn(at.clone().add(0, ITEM_RISE, 0), ItemDisplay.class, display -> {
                display.setItemStack(new ItemStack(main.material()));
                display.setPersistent(false);
                display.setTransformation(scaled(ITEM_SCALE));
            });
            spawned.add(item.getUniqueId());
        }
        return spawned;
    }

    // The zone a mine belongs to: the first zone that mines its most common block
    private UpgradeZone zoneOf(Mine mine) {
        List<MineBlock> byShare = mine.getBlocks().stream()
                .sorted(Comparator.comparingDouble(MineBlock::percentage).reversed()).toList();
        for (MineBlock block : byShare) {
            for (String id : registry.getZoneSources().zonesOfBlock(block.id())) {
                UpgradeZone zone = registry.getUpgradeZone(id);
                if (zone != null) return zone;
            }
        }
        return null;
    }

    // Every block a quarter turn further, the client eases it round in between
    private void spin() {
        turn++;
        float angle = (float) (turn * Math.PI / 2);
        for (Shown entry : shown.values()) {
            for (UUID uuid : entry.entities()) {
                if (!(Bukkit.getEntity(uuid) instanceof ItemDisplay item)) continue;
                Transformation now = item.getTransformation();
                item.setInterpolationDelay(0);
                item.setInterpolationDuration(SPIN_TICKS);
                item.setTransformation(new Transformation(now.getTranslation(), new Quaternionf().rotateY(angle),
                        now.getScale(), now.getRightRotation()));
            }
        }
    }

    private static Transformation scaled(float scale) {
        return new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f());
    }

    // The middle of the box's top, null when its world is not loaded
    private static Location top(Box box) {
        World world = Bukkit.getWorld(box.world());
        if (world == null) return null;
        return new Location(world, (box.x1() + box.x2() + 1) / 2.0, box.y2() + 1, (box.z1() + box.z2() + 1) / 2.0);
    }

    private static boolean alive(Shown entry) {
        for (UUID uuid : entry.entities()) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity == null || !entity.isValid()) return false;
        }
        return true;
    }

    private void remove(String name) {
        Shown entry = shown.remove(name);
        if (entry == null) return;
        for (UUID uuid : entry.entities()) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null) entity.remove();
        }
    }
}
