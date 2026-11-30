package org.charky.aurora.features.movement;

import org.charky.aurora.features.metrics.Metrics;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HappyGhast;
import org.bukkit.entity.Horse;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Steerable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.perk.Perk;
import org.charky.aurora.features.perk.PerkManager;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;
import org.charky.aurora.features.tool.Realms.Realm;
import org.charky.aurora.features.tool.ToolManager;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Mounts. Right clicking a mount's saddle puts you on it, getting off (shift) makes it
// vanish. The horse and the camel are part of the main progression: the horse bought at
// the Oak Grove and levelled in the zone shops of Verdant Groves and the overworld
// regions after it, its saddle a tool with Gallop (speed) and Leap (jump), its armour
// (leather to netherite) showing how far it has come; the camel bought at The Dunes and
// given Gallop through Dunesworld (camels wear no armour). Every other mount is bought in /shop with Essence, then
// levelled there with Essence too: Speed (10 levels) and, for the horse kind, Jump (5).
// The horse, donkey, mule, skeleton and zombie horse, camel and happy ghast steer the
// vanilla way; the pig, chicken and strider walk where you look, the phantom flies
// there and the nautilus swims there. A mount cannot be hurt, only its owner rides it
public class MountManager implements Listener {
    private static final String ITEM_PREFIX = "mount_";
    public static final String HORSE_TOOL = "horse";
    private static final String HORSE_REALM = "verdant";
    // The mounts that are zone shop tools, by tool id, and the zone that sells them
    private record ToolMount(Mount mount, String shop) {
    }

    private static final Map<String, ToolMount> TOOL_MOUNTS = Map.of(
            HORSE_TOOL, new ToolMount(Mount.HORSE, "the Oak Grove"),
            "camel", new ToolMount(Mount.CAMEL, "The Dunes"));
    private static final double JUMP = 0.45;
    // The phantom rises and sinks this fast with jump held, or flying backwards
    private static final double PHANTOM_CLIMB = 0.4;
    // What a Speed or Jump level costs with Essence: the mount's price times this, times the level
    public static final double SPEED_PRICE = 0.15;
    public static final double JUMP_PRICE = 0.2;
    private static final List<Material> HORSE_ARMOUR = List.of(Material.AIR, Material.LEATHER_HORSE_ARMOR,
            Material.COPPER_HORSE_ARMOR, Material.IRON_HORSE_ARMOR, Material.GOLDEN_HORSE_ARMOR, Material.DIAMOND_HORSE_ARMOR,
            Material.NETHERITE_HORSE_ARMOR);

    // A mount out under its owner, at the levels they have
    private record Ride(Entity entity, Mount mount, int speedLevel) {
    }

    private final Plugin plugin;
    private final DataRegistry registry;
    private final PerkManager perks;
    private final PlayerManager players;
    private ToolManager tools;
    private final NamespacedKey ownerKey;
    // owner -> the mount they are riding
    private final Map<UUID, Ride> riding = new HashMap<>();

    public MountManager(Plugin plugin, DataRegistry registry, PerkManager perks, PlayerManager players) {
        this.plugin = plugin;
        this.registry = registry;
        this.perks = perks;
        this.players = players;
        this.ownerKey = new NamespacedKey(plugin, "mount_owner");
        Bukkit.getScheduler().runTaskTimer(plugin, this::steer, 1L, 1L);
    }

    // The tools come later in startup than the mounts
    public void setTools(ToolManager tools) {
        this.tools = tools;
    }

    public void giveSaddle(Player player, String mount) {
        ItemStack saddle = registry.getAllItems().get(ITEM_PREFIX + mount);
        if (saddle == null) return;
        if (player.getInventory().firstEmpty() == -1) {
            TextUtils.error(player, "Your inventory is full");
            return;
        }
        player.getInventory().addItem(saddle.clone());
    }

    // ---- Essence levels ----

    private static String key(Perk perk, String stat) {
        return perk.id() + "." + stat;
    }

    public int speedLevel(Player player, Perk perk) {
        return perks.raw(player.getUniqueId(), key(perk, "speed"));
    }

    public int jumpLevel(Player player, Perk perk) {
        return perks.raw(player.getUniqueId(), key(perk, "jump"));
    }

    // The mount a mount perk gives, null for any other perk
    public static Mount mountOf(Perk perk) {
        return perk.mount() == null ? null : Mount.byId(perk.mount());
    }

    public static int maxLevel(Perk perk, String stat) {
        Mount mount = mountOf(perk);
        if (mount == null) return 0;
        return stat.equals("speed") ? mount.speedLevels() : mount.jumpLevels();
    }

    public static int price(Perk perk, String stat, int level) {
        return (int) Math.round(perk.cost(1) * (stat.equals("speed") ? SPEED_PRICE : JUMP_PRICE) * level);
    }

    // A mount's next Speed or Jump level for Essence. Null if it was bought, otherwise why not
    public String buyLevel(Player player, Perk perk, String stat) {
        if (mountOf(perk) == null || !perks.owns(player, perk)) return "Buy the mount first";
        int now = stat.equals("speed") ? speedLevel(player, perk) : jumpLevel(player, perk);
        int max = maxLevel(perk, stat);
        if (now >= max) return "That is at its highest level";
        int price = price(perk, stat, now + 1);
        PlayerData data = players.get(player);
        if (data == null) return "Your profile is still loading";
        if (!data.spendEssence(price)) return "You need " + (price - data.getEssence()) + " more Essence";
        Metrics.essence(player, -price, "mount");
        perks.setRaw(player.getUniqueId(), key(perk, stat), now + 1);
        Metrics.event(player, "mount_level", Metrics.kv("mount", perk.mount(), "stat", stat, "level", now + 1, "price", price));
        player.playSound(player.getLocation(), Sound.ENTITY_HORSE_ARMOR, 0.8f, 1.2f);
        return null;
    }

    // Mounts bought before levels: level 2 and 3 become 3 and 6 Speed levels, whoever
    // bought the horse with Essence has it unlocked in the zone shops' progression, and
    // whoever bought the camel with Essence has that Essence back
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        for (Perk perk : Perk.values()) {
            if (perk.mount() == null) continue;
            int old = perks.level(player, perk);
            if (old > 1 && perks.raw(uuid, key(perk, "moved")) == 0) {
                perks.setRaw(uuid, key(perk, "speed"), Math.max(speedLevel(player, perk), (old - 1) * 3));
                perks.setRaw(uuid, key(perk, "moved"), 1);
            }
        }
        if (tools != null && perks.owns(player, Perk.MOUNT_HORSE) && !tools.owns(uuid, HORSE_TOOL)
                && perks.raw(uuid, key(Perk.MOUNT_HORSE, "moved")) == 0) {
            tools.set(uuid, HORSE_REALM, HORSE_TOOL, "material", 0);
            perks.setRaw(uuid, key(Perk.MOUNT_HORSE, "moved"), 1);
            TextUtils.send(player, "<gold>Your horse is now part of the zone shops: level it at the Verdant Groves traders and beyond");
        }
        refundCamel(player);
    }

    // The Essence camel and every Speed level bought for it, back as Essence; Speed levels
    // its old perk levels turned into were free and are not paid back. Tried again next
    // join while the profile is still loading
    private void refundCamel(Player player) {
        int level = perks.level(player, Perk.MOUNT_CAMEL);
        PlayerData data = players.get(player);
        if (level == 0 || data == null) return;
        UUID uuid = player.getUniqueId();
        int refund = 0;
        for (int l = 1; l <= level; l++) refund += Perk.MOUNT_CAMEL.cost(l);
        for (int l = (level - 1) * 3 + 1; l <= speedLevel(player, Perk.MOUNT_CAMEL); l++) refund += price(Perk.MOUNT_CAMEL, "speed", l);
        perks.setRaw(uuid, Perk.MOUNT_CAMEL.id(), 0);
        perks.setRaw(uuid, key(Perk.MOUNT_CAMEL, "speed"), 0);
        data.addEssence(refund);
        Metrics.essence(player, refund, "refund");
        Metrics.event(player, "mount_refund", Metrics.kv("mount", "camel", "essence", refund));
        TextUtils.send(player, "<gold>The camel is sold at The Dunes now: your <aqua>" + refund
                + " Essence</aqua> <gold>for it is back");
    }

    // ---- Riding ----

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        String id = DataRegistry.itemId(item);
        String tool = ToolManager.toolId(item);
        // The old Essence horse and camel saddles ride the progression ones too
        if (tool == null && id != null && id.startsWith(ITEM_PREFIX)) tool = id.substring(ITEM_PREFIX.length());
        boolean toolMount = tool != null && TOOL_MOUNTS.containsKey(tool);
        if (!toolMount && (id == null || !id.startsWith(ITEM_PREFIX))) return;
        event.setCancelled(true);

        Player player = event.getPlayer();
        if (player.isInsideVehicle()) return;
        if (toolMount) {
            rideTool(player, tool);
            return;
        }
        Perk perk = Perk.byId(id);
        if (perk == null || !perks.owns(player, perk)) {
            TextUtils.error(player, "This saddle is not yours");
            return;
        }
        Mount mount = mountOf(perk);
        if (mount == null) return;
        summon(player, mount, speedLevel(player, perk), jumpLevel(player, perk), mount.nautilusArmour(speedLevel(player, perk)));
    }

    // A zone shop mount at the Gallop, Leap and armour its owner has where they stand
    private void rideTool(Player player, String tool) {
        UUID uuid = player.getUniqueId();
        ToolMount ride = TOOL_MOUNTS.get(tool);
        if (tools == null || !tools.owns(uuid, tool)) {
            TextUtils.error(player, "Buy the " + tool + " at " + ride.shop() + " first");
            return;
        }
        Realm realm = tools.realmOf(player);
        Map<String, Integer> stats = realm == null ? Map.of() : tools.effective(uuid, realm, tool);
        int armour = Math.clamp(stats.getOrDefault("material", 0), 0, HORSE_ARMOUR.size() - 1);
        summon(player, ride.mount(), stats.getOrDefault("mount_speed", 0), stats.getOrDefault("mount_jump", 0),
                HORSE_ARMOUR.get(armour) == Material.AIR ? null : HORSE_ARMOUR.get(armour));
    }

    private static void attribute(Entity entity, Attribute attribute, double value) {
        if (!(entity instanceof LivingEntity living)) return;
        AttributeInstance instance = living.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    private void summon(Player player, Mount mount, int speedLevel, int jumpLevel, Material armour) {
        UUID uuid = player.getUniqueId();
        dismiss(uuid);
        Location at = player.getLocation();

        Entity entity = at.getWorld().spawnEntity(at, mount.type());
        entity.setPersistent(false);
        entity.setInvulnerable(true);
        entity.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, uuid.toString());
        if (entity instanceof LivingEntity living) living.setRemoveWhenFarAway(false);

        if (entity instanceof AbstractHorse horse) {
            horse.setAdult();
            horse.setTamed(true);
            horse.setOwner(player);
            horse.getInventory().setSaddle(new ItemStack(Material.SADDLE));
            if (horse instanceof Horse real && armour != null) real.getInventory().setArmor(new ItemStack(armour));
        }
        if (entity instanceof Steerable steerable) steerable.setSaddle(true);
        if (entity instanceof HappyGhast ghast) ghast.getEquipment().setItem(EquipmentSlot.BODY, new ItemStack(Material.WHITE_HARNESS));
        if (mount == Mount.NAUTILUS && entity instanceof LivingEntity living) {
            living.getEquipment().setItem(EquipmentSlot.SADDLE, new ItemStack(Material.SADDLE));
            if (armour != null) living.getEquipment().setItem(EquipmentSlot.BODY, new ItemStack(armour));
        }
        if (entity instanceof Phantom phantom) {
            phantom.setAware(false);
            phantom.setShouldBurnInDay(false);
        }

        switch (mount.steering()) {
            // No wandering of its own, it only goes where the rider steers it
            case WALK, SWIM -> {
                if (entity instanceof Mob mob) Bukkit.getMobGoals().removeAllGoals(mob);
            }
            case FLY -> entity.setGravity(false);
            case VANILLA -> {
                attribute(entity, Attribute.MOVEMENT_SPEED, mount.speed(speedLevel));
                if (mount.hasJump()) attribute(entity, Attribute.JUMP_STRENGTH, mount.jump(jumpLevel));
            }
            case VANILLA_FLYING -> attribute(entity, Attribute.FLYING_SPEED, mount.speed(speedLevel));
        }

        entity.addPassenger(player);
        riding.put(uuid, new Ride(entity, mount, speedLevel));
        Metrics.event(player, "mount_ride", Metrics.kv("mount", mount.id(), "speed", speedLevel, "jump", jumpLevel,
                "world", at.getWorld().getName()));
        player.playSound(at, Sound.ENTITY_HORSE_SADDLE, 1f, 1.2f);
    }

    private void dismiss(UUID owner) {
        Ride ride = riding.remove(owner);
        if (ride != null && ride.entity().isValid()) {
            ride.entity().eject();
            ride.entity().remove();
        }
    }

    // Each tick: the pig, chicken and strider walk where their rider looks and presses,
    // the phantom flies there, the nautilus swims there. The others are vanilla steered
    private void steer() {
        for (Ride ride : riding.values()) {
            Mount.Steering steering = ride.mount().steering();
            if (steering != Mount.Steering.WALK && steering != Mount.Steering.FLY && steering != Mount.Steering.SWIM) continue;
            Entity mount = ride.entity();
            if (!mount.isValid() || mount.getPassengers().isEmpty()) continue;
            if (!(mount.getPassengers().getFirst() instanceof Player rider)) continue;

            Input input = rider.getCurrentInput();
            Location eye = rider.getLocation();
            double speed = ride.mount().speed(ride.speedLevel());
            if (steering == Mount.Steering.FLY) fly(mount, input, eye, speed);
            else if (steering == Mount.Steering.SWIM) {
                if (mount.isInWater()) fly(mount, input, eye, speed);
                else walk(mount, input, eye.getYaw(), speed * 0.25);
            } else walk(mount, input, eye.getYaw(), speed);
        }
    }

    private static void walk(Entity mount, Input input, float yaw, double speed) {
        Vector forward = new Vector(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
        Vector side = new Vector(forward.getZ(), 0, -forward.getX());
        Vector move = new Vector();
        if (input.isForward()) move.add(forward);
        if (input.isBackward()) move.subtract(forward);
        if (input.isLeft()) move.add(side);
        if (input.isRight()) move.subtract(side);
        if (move.lengthSquared() > 0) move.normalize().multiply(speed);

        double y = mount.getVelocity().getY();
        if (input.isJump() && mount.isOnGround()) y = JUMP;
        mount.setVelocity(move.setY(y));
        mount.setRotation(yaw, 0);
    }

    // Forward flies the way the rider looks, up and down included. Nothing held hovers,
    // jump climbs straight up
    private static void fly(Entity mount, Input input, Location eye, double speed) {
        Vector move = new Vector();
        if (input.isForward()) move.add(eye.getDirection().multiply(speed));
        if (input.isBackward()) move.add(eye.getDirection().multiply(-speed / 2));
        if (input.isJump()) move.setY(Math.max(move.getY(), PHANTOM_CLIMB));
        mount.setVelocity(move);
        mount.setRotation(eye.getYaw(), eye.getPitch());
    }

    // Getting off, shift, sends the mount away. Vanilla also throws a rider off in deep
    // water; the mounts that swim keep their rider unless they shift
    @EventHandler(ignoreCancelled = true)
    public void onDismount(EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        UUID uuid = player.getUniqueId();
        Ride ride = riding.get(uuid);
        if (ride == null || !ride.entity().equals(event.getDismounted())) return;
        boolean swims = ride.mount().swims(ride.speedLevel()) || ride.mount() == Mount.NAUTILUS;
        if (swims && !player.isSneaking() && ride.entity().isInWater() && event.isCancellable()) {
            event.setCancelled(true);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> dismiss(uuid));
    }

    // Nobody but the owner steers. The camel's back seat is anyone's while its owner rides it
    @EventHandler(ignoreCancelled = true)
    public void onMount(EntityMountEvent event) {
        String owner = event.getMount().getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        if (owner == null || owner.equals(event.getEntity().getUniqueId().toString())) return;
        boolean ownerOn = event.getMount().getPassengers().stream()
                .anyMatch(passenger -> passenger.getUniqueId().toString().equals(owner));
        if (!(event.getMount() instanceof org.bukkit.entity.Camel) || !ownerOn) event.setCancelled(true);
    }

    // Riding a mount never hurts: a horse or camel landing from a jump passes its fall
    // to the rider in vanilla
    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL || !(event.getEntity() instanceof Player player)) return;
        // The owner, and a passenger on someone's mount
        if (player.getVehicle() != null && player.getVehicle().getPersistentDataContainer().has(ownerKey, PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    // A mount never catches fire, the phantom in daylight and the strider's rider on lava included
    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(ownerKey, PersistentDataType.STRING)) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        dismiss(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        dismiss(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        dismiss(event.getPlayer().getUniqueId());
    }

    public void shutdown() {
        for (UUID owner : riding.keySet().toArray(UUID[]::new)) dismiss(owner);
    }
}
