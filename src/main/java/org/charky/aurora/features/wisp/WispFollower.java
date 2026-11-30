package org.charky.aurora.features.wisp;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.models.PetModel;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

// What everyone sees of a wisp: a small glowing crystal floating by its player's
// shoulder, bobbing, with each carried pet a little turning block circling it. Moved
// every few ticks and eased by the client in between, never saved with the chunk.
// Hidden in places that are not the main game (the Gauntlet) and for spectators
public class WispFollower implements Listener {
    private static final long EVERY_TICKS = 2L;
    private static final float ORB_SCALE = 0.35f;
    private static final float PET_SCALE = 0.25f;
    private static final double ORBIT = 0.55;
    private static final Color GLOW = Color.fromRGB(0x91EAE4);

    private record Shown(int version, ItemDisplay orb, List<ItemDisplay> pets) {
    }

    private final WispManager wisps;
    private final DataRegistry registry;
    // Where a wisp is not shown, the Gauntlet's worlds
    private final Predicate<Player> hidden;
    private final Map<UUID, Shown> shown = new HashMap<>();
    private long tick;

    public WispFollower(Plugin plugin, WispManager wisps, DataRegistry registry, Predicate<Player> hidden) {
        this.wisps = wisps;
        this.registry = registry;
        this.hidden = hidden;
        Bukkit.getScheduler().runTaskTimer(plugin, this::move, 20L, EVERY_TICKS);
    }

    private void move() {
        tick += EVERY_TICKS;
        for (UUID uuid : List.copyOf(shown.keySet())) {
            if (Bukkit.getPlayer(uuid) == null) remove(uuid);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            if (player.getGameMode() == GameMode.SPECTATOR || player.isInvisible() || hidden.test(player)) {
                remove(uuid);
                continue;
            }
            Location base = spot(player);
            Shown current = shown.get(uuid);
            if (current == null || current.version() != wisps.version(uuid) || !alive(current)
                    || current.orb().getWorld() != player.getWorld()) {
                remove(uuid);
                current = spawn(player, base);
                shown.put(uuid, current);
            }
            place(current, base);
        }
    }

    // Over the player's right shoulder, a little behind, bobbing up and down
    private Location spot(Player player) {
        Location at = player.getLocation();
        double yaw = Math.toRadians(at.getYaw());
        Vector forward = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        double bob = Math.sin(tick / 10.0) * 0.08;
        return at.clone().add(right.multiply(0.8)).add(forward.multiply(-0.3)).add(0, 1.9 + bob, 0);
    }

    private Shown spawn(Player player, Location base) {
        ItemDisplay orb = display(base, new ItemStack(Material.END_CRYSTAL), ORB_SCALE);
        orb.setGlowing(true);
        orb.setGlowColorOverride(GLOW);
        List<ItemDisplay> pets = new ArrayList<>();
        for (OwnedPet pet : wisps.carried(player.getUniqueId())) {
            PetModel model = registry.getPet(pet.pet());
            Material item = model == null ? null : Material.matchMaterial(model.item);
            pets.add(display(base, new ItemStack(item == null || !item.isItem() ? Material.STONE : item), PET_SCALE));
        }
        return new Shown(wisps.version(player.getUniqueId()), orb, pets);
    }

    private void place(Shown wisp, Location base) {
        turn(wisp.orb(), tick / 8.0);
        wisp.orb().teleport(base);
        int count = wisp.pets().size();
        for (int i = 0; i < count; i++) {
            double angle = tick / 12.0 + i * Math.PI * 2 / count;
            Location at = base.clone().add(Math.cos(angle) * ORBIT, Math.sin(angle * 2) * 0.08, Math.sin(angle) * ORBIT);
            ItemDisplay pet = wisp.pets().get(i);
            turn(pet, -tick / 6.0);
            pet.teleport(at);
        }
        if (tick % 10 == 0) base.getWorld().spawnParticle(Particle.END_ROD, base, 1, 0.05, 0.05, 0.05, 0.005);
    }

    private static ItemDisplay display(Location at, ItemStack item, float scale) {
        return at.getWorld().spawn(at, ItemDisplay.class, display -> {
            display.setItemStack(item);
            display.setPersistent(false);
            display.setTeleportDuration((int) EVERY_TICKS + 1);
            display.setBillboard(Display.Billboard.FIXED);
            display.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(scale, scale, scale), new AxisAngle4f()));
        });
    }

    private static void turn(ItemDisplay display, double angle) {
        Transformation now = display.getTransformation();
        display.setInterpolationDelay(0);
        display.setInterpolationDuration((int) EVERY_TICKS + 1);
        display.setTransformation(new Transformation(now.getTranslation(), new Quaternionf().rotateY((float) angle),
                now.getScale(), now.getRightRotation()));
    }

    private static boolean alive(Shown wisp) {
        if (!wisp.orb().isValid()) return false;
        for (Entity pet : wisp.pets()) if (!pet.isValid()) return false;
        return true;
    }

    private void remove(UUID uuid) {
        Shown wisp = shown.remove(uuid);
        if (wisp == null) return;
        wisp.orb().remove();
        wisp.pets().forEach(Entity::remove);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        remove(event.getPlayer().getUniqueId());
    }

    public void shutdown() {
        List.copyOf(shown.keySet()).forEach(this::remove);
    }
}
