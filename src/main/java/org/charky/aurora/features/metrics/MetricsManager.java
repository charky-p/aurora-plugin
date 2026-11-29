package org.charky.aurora.features.metrics;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.charky.aurora.common.loot.MenuItem;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.database.MetricStore;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;
import org.charky.aurora.features.spawner.MobData;
import org.charky.aurora.features.tool.Realms.Realm;
import org.charky.aurora.features.tool.ToolManager;
import org.charky.aurora.features.tool.UpgradeZone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

// Play metrics for balancing: how long players really spend in each zone, what they
// earn there a minute and with what gear, when they buy each upgrade, die and leave.
// Nothing here changes the game or is shown to players. Counted on the main thread
// into one bucket a player, minute and zone, written to metrics.db once the minute is
// over. Idle time is not counted: a minute's active seconds are the 5 second slots
// with a swing, a hit, a catch or a purchase in them. The Gauntlet is left out, it
// keeps its own history
public class MetricsManager implements Listener {
    private static final long FLUSH_TICKS = 20L * 60;
    private static final int SLOT_SECONDS = 5;
    // What a minute is filed under when nothing says which zone it was
    private static final String NO_ZONE = "none";

    private final DataRegistry registry;
    private final MetricStore store;
    private final PlayerManager players;
    private final ToolManager tools;
    // Players whose actions are not counted, the ones in the Gauntlet
    private final Predicate<Player> ignored;
    private final BukkitTask flush;

    private final Map<Key, Bucket> buckets = new HashMap<>();
    private final List<MetricStore.Event> events = new ArrayList<>();
    private final List<MetricStore.GauntletRunRow> runs = new ArrayList<>();
    private final List<MetricStore.GauntletFloorRow> floors = new ArrayList<>();
    private final List<MetricStore.PlayerSeen> seen = new ArrayList<>();
    private final List<MetricStore.MineReset> mines = new ArrayList<>();
    // Essence by player, minute and source: {gained, spent}
    private final Map<EssenceKey, long[]> essence = new HashMap<>();
    // Active seconds since the player's last upgrade in each zone, and since their last
    // upgrade anywhere, for how long a step took to afford. Kept across rejoins until a
    // restart; from=start on the upgrade says the count began at a restart or first join
    private final Map<ZoneKey, Integer> activeInZone = new HashMap<>();
    private final Map<UUID, Integer> activeAnywhere = new HashMap<>();
    private final java.util.Set<ZoneKey> upgradedIn = new java.util.HashSet<>();
    // This session: active seconds, the last thing done, whether it is their first
    private final Map<UUID, Integer> sessionActive = new HashMap<>();
    private final Map<UUID, String> lastKind = new HashMap<>();
    private final java.util.Set<UUID> firstSession = new java.util.HashSet<>();
    // The Aurora menu each player has open: name, when, clicks, whether they spent in it
    private final Map<UUID, OpenMenu> openMenus = new HashMap<>();
    private static final double NEAR_BLOCKS = 32;
    // The zone each player last did something in, for what names no zone (a death) and
    // to pick between the zones a mob lives in
    private final Map<UUID, String> lastZone = new HashMap<>();
    private final Map<UUID, Long> joinedAt = new HashMap<>();
    // When each player last moved, for AFK in the presence rows
    private final Map<UUID, Long> lastMoved = new HashMap<>();
    private static final long AFK_MS = 120_000;
    private java.util.function.Function<Player, String> modes = player -> "main";

    private record Key(UUID uuid, long minute, String zone) {
    }

    private record EssenceKey(UUID uuid, long minute, String source) {
    }

    private record ZoneKey(UUID uuid, String zone) {
    }

    private static class OpenMenu {
        final String name;
        final long opened = System.currentTimeMillis();
        int clicks;
        boolean spent;

        OpenMenu(String name) {
            this.name = name;
        }
    }

    private static class Bucket {
        long lastSlot = -1;
        int activeSeconds;
        int blocks;
        int kills;
        int deaths;
        int gated;
        final Map<String, Long> gained = new TreeMap<>();
        int level;
        String realm = "";
        String gear = "";
        long essence;
        long xp;
    }

    public MetricsManager(Plugin plugin, DataRegistry registry, MetricStore store, PlayerManager players,
                          ToolManager tools, Predicate<Player> ignored) {
        this.registry = registry;
        this.store = store;
        this.players = players;
        this.tools = tools;
        this.ignored = ignored;
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) joinedAt.put(player.getUniqueId(), now);
        this.flush = Bukkit.getScheduler().runTaskTimer(plugin, () -> flush(false), FLUSH_TICKS, FLUSH_TICKS);
        Metrics.set(this);
    }

    // A block broken in a mine, with what it dropped
    public void mined(Player player, String blockId, List<MenuItem> drops) {
        Bucket bucket = touch(player, zoneOf(player, registry.getZoneSources().zonesOfBlock(blockId)));
        if (bucket == null) return;
        bucket.blocks++;
        add(bucket, drops);
    }

    // A swing at a block the pick has too little Fortune for
    public void gatedBlock(Player player, String blockId) {
        Bucket bucket = touch(player, zoneOf(player, registry.getZoneSources().zonesOfBlock(blockId)));
        if (bucket != null) bucket.gated++;
    }

    // A mob killed, with the resources it dropped. gated when Looting was too low to get any
    public void killed(Player player, String mobId, List<MenuItem> drops, boolean gated) {
        Bucket bucket = touch(player, zoneOf(player, registry.getZoneSources().zonesOfMob(mobId)));
        if (bucket == null) return;
        bucket.kills++;
        if (gated) bucket.gated++;
        add(bucket, drops);
    }

    // A fish caught at a spot, filed under fishing_<spot> apart from the zones
    public void fished(Player player, String spot, List<MenuItem> drops) {
        Bucket bucket = touch(player, "fishing_" + spot);
        if (bucket != null) add(bucket, drops);
    }

    // An upgrade step bought: the tool, stat and level it reached and what it cost
    public void bought(Player player, UpgradeZone zone, UpgradeZone.Step step, boolean zoneMaxed) {
        if (ignored.test(player)) return;
        touch(player, zone.id());
        String cost = step.costs().stream().map(item -> item.getId() + ":" + item.getAmount())
                .collect(Collectors.joining("|"));
        UUID uuid = player.getUniqueId();
        ZoneKey key = new ZoneKey(uuid, zone.id());
        int inZone = activeInZone.getOrDefault(key, 0);
        int anywhere = activeAnywhere.getOrDefault(uuid, 0);
        String from = upgradedIn.add(key) ? "start" : "upgrade";
        activeInZone.put(key, 0);
        activeAnywhere.put(uuid, 0);
        spentInMenu(uuid);
        event(player, "upgrade", zone.id(), step.tool() + "." + step.stat() + "=" + step.level() + " cost=" + cost
                + " active=" + inZone + " active_any=" + anywhere + " from=" + from);
        if (zoneMaxed) event(player, "zone_maxed", zone.id(), registry.getRegions().of(zone.id()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        joinedAt.put(player.getUniqueId(), System.currentTimeMillis());
        lastMoved.put(player.getUniqueId(), System.currentTimeMillis());
        seen.add(seen(player, true));
        sessionActive.put(player.getUniqueId(), 0);
        if (!player.hasPlayedBefore()) firstSession.add(player.getUniqueId());
        // The profile is still loading here, so the level is only on the quit
        event(player, "join", null, player.hasPlayedBefore() ? "" : "first");
    }

    // LOWEST, so it runs before the profile is saved and dropped
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        Long joined = joinedAt.remove(uuid);
        long seconds = joined == null ? 0 : (System.currentTimeMillis() - joined) / 1000;
        PlayerData data = players.get(player);
        lastMoved.remove(uuid);
        seen.add(seen(player, false));
        // Where the session ended: what they were doing, the last thing they did and the
        // menu they had open, for where new players drop off
        OpenMenu menu = openMenus.get(uuid);
        Integer active = sessionActive.remove(uuid);
        event(player, "quit", lastZone.remove(uuid), "seconds=" + seconds + " level=" + (data == null ? 0 : data.getLevel())
                + " essence=" + (data == null ? 0 : data.getEssence()) + " world=" + player.getWorld().getName()
                + " " + Metrics.kv("active", active == null ? 0 : active, "mode", modes.apply(player),
                "last", lastKind.getOrDefault(uuid, "none"), "menu", menu == null ? "none" : menu.name)
                + (firstSession.remove(uuid) ? " first=yes" : ""));
        lastKind.remove(uuid);
    }

    // Hits on a mob count as being active, so a long fight is not idle time
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof Player) return;
        Player player = attacker(event.getDamager());
        MobData mob = registry.mobOf(event.getEntity());
        if (player == null || mob == null) return;
        touch(player, zoneOf(player, registry.getZoneSources().zonesOfMob(mob.id())));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        if (ignored.test(player)) return;
        String zone = lastZone.getOrDefault(player.getUniqueId(), NO_ZONE);
        Bucket bucket = touch(player, zone);
        if (bucket != null) bucket.deaths++;
        event(player, "death", zone, killer(player.getLastDamageCause()));
    }

    // Writes every minute that is over, or every minute at all on shutdown
    private void flush(boolean all) {
        long minute = currentMinute();
        List<MetricStore.Minute> rows = new ArrayList<>();
        Iterator<Map.Entry<Key, Bucket>> it = buckets.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, Bucket> entry = it.next();
            Key key = entry.getKey();
            if (!all && key.minute() >= minute) continue;
            Bucket b = entry.getValue();
            rows.add(new MetricStore.Minute(key.uuid(), key.minute(), key.zone(), Math.min(60, b.activeSeconds),
                    b.blocks, b.kills, b.deaths, b.gated, encode(b.gained), b.level, b.realm, b.gear, b.essence, b.xp));
            it.remove();
        }
        List<MetricStore.EssenceFlow> flows = new ArrayList<>();
        Iterator<Map.Entry<EssenceKey, long[]>> eit = essence.entrySet().iterator();
        while (eit.hasNext()) {
            Map.Entry<EssenceKey, long[]> entry = eit.next();
            EssenceKey key = entry.getKey();
            if (!all && key.minute() >= minute) continue;
            flows.add(new MetricStore.EssenceFlow(key.uuid(), key.minute(), key.source(), entry.getValue()[0], entry.getValue()[1]));
            eit.remove();
        }
        store.writeAsync(new MetricStore.Batch(rows, new ArrayList<>(events), new ArrayList<>(runs), new ArrayList<>(floors),
                all ? List.of() : presence(minute - 1), new ArrayList<>(seen), flows,
                all ? List.of() : List.of(server(minute - 1)), new ArrayList<>(mines)));
        seen.clear();
        mines.clear();
        events.clear();
        runs.clear();
        floors.clear();
    }

    // Where every online player is this minute, and whether they have been still for AFK_MS
    private List<MetricStore.Presence> presence(long minute) {
        List<MetricStore.Presence> rows = new ArrayList<>();
        long now = System.currentTimeMillis();
        List<? extends Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        for (Player player : online) {
            Long last = lastMoved.get(player.getUniqueId());
            boolean afk = last == null || now - last > AFK_MS;
            String mode = modes.apply(player);
            // Who was close by, for who plays together
            StringJoiner near = new StringJoiner(",");
            int count = 0;
            for (Player other : online) {
                if (other == player || other.getWorld() != player.getWorld()) continue;
                if (other.getLocation().distanceSquared(player.getLocation()) > NEAR_BLOCKS * NEAR_BLOCKS) continue;
                near.add(other.getUniqueId().toString());
                count++;
            }
            rows.add(new MetricStore.Presence(player.getUniqueId(), minute, mode, player.getWorld().getName(),
                    mode.equals("main") ? lastZone.getOrDefault(player.getUniqueId(), NO_ZONE) : null, afk, count,
                    near.toString()));
        }
        return rows;
    }

    // The server's health as a minute ends: Paper's one minute TPS and average tick time,
    // loaded chunks and entities over every world, and the heap in use
    private static MetricStore.ServerMinute server(long minute) {
        int chunks = 0, entities = 0;
        for (org.bukkit.World world : Bukkit.getWorlds()) {
            chunks += world.getChunkCount();
            entities += world.getEntityCount();
        }
        Runtime runtime = Runtime.getRuntime();
        long used = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        return new MetricStore.ServerMinute(minute, Math.min(20.0, Bukkit.getTPS()[0]), Bukkit.getAverageTickTime(),
                Bukkit.getOnlinePlayers().size(), chunks, entities, used, runtime.maxMemory() / (1024 * 1024));
    }

    // What a player is doing for the presence rows: "main" unless something says otherwise
    // (the Gauntlet: gauntlet_lobby, gauntlet_run, gauntlet_pvp, gauntlet_duel, gauntlet_spectate; a build world: build)
    public void setModes(java.util.function.Function<Player, String> modes) {
        this.modes = modes;
    }

    // Moving to another block, or turning, counts as not being AFK
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(org.bukkit.event.player.PlayerMoveEvent event) {
        org.bukkit.Location from = event.getFrom(), to = event.getTo();
        if (from.getBlockX() != to.getBlockX() || from.getBlockZ() != to.getBlockZ() || from.getYaw() != to.getYaw()) {
            lastMoved.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());
        }
    }

    public void shutdown() {
        flush.cancel();
        flush(true);
    }

    // The bucket of this player's current minute in the zone, marked active. Null for
    // someone not counted
    private Bucket touch(Player player, String zone) {
        if (ignored.test(player)) return null;
        UUID uuid = player.getUniqueId();
        if (!NO_ZONE.equals(zone)) lastZone.put(uuid, zone);
        long now = System.currentTimeMillis() / 1000;
        Bucket bucket = buckets.computeIfAbsent(new Key(uuid, now / 60, zone), key -> snapshot(player));
        long slot = now / SLOT_SECONDS;
        if (slot != bucket.lastSlot) {
            bucket.lastSlot = slot;
            bucket.activeSeconds += SLOT_SECONDS;
            if (!NO_ZONE.equals(zone)) activeInZone.merge(new ZoneKey(uuid, zone), SLOT_SECONDS, Integer::sum);
            activeAnywhere.merge(uuid, SLOT_SECONDS, Integer::sum);
            sessionActive.merge(uuid, SLOT_SECONDS, Integer::sum);
        }
        return bucket;
    }

    // A new bucket with the level and gear the player has as the minute starts
    private Bucket snapshot(Player player) {
        Bucket bucket = new Bucket();
        PlayerData data = players.get(player);
        bucket.level = data == null ? 0 : data.getLevel();
        bucket.essence = data == null ? 0 : data.getEssence();
        bucket.xp = data == null ? 0 : data.getXp();
        Realm realm = tools.realmOf(player);
        if (realm == null) return bucket;
        bucket.realm = realm.id();
        StringJoiner gear = new StringJoiner("|");
        for (String tool : registry.getToolIds()) {
            if (!tools.owns(player.getUniqueId(), tool)) continue;
            new TreeMap<>(tools.effective(player.getUniqueId(), realm, tool)).forEach((stat, level) -> {
                if (level != 0) gear.add(tool + "." + stat + "=" + level);
            });
        }
        bucket.gear = gear.toString();
        return bucket;
    }

    // The zone a block or mob belongs to: the one the player was last in when it is one
    // of them, else the first. A block or mob no zone has goes under the last zone
    private String zoneOf(Player player, List<String> zones) {
        String last = lastZone.get(player.getUniqueId());
        if (zones.isEmpty()) return last == null ? NO_ZONE : last;
        return last != null && zones.contains(last) ? last : zones.getFirst();
    }

    private void event(Player player, String kind, String zone, String detail) {
        events.add(new MetricStore.Event(System.currentTimeMillis(), player.getUniqueId(), kind, zone, detail));
        noteKind(player.getUniqueId(), kind);
    }

    // The last thing a player did, for the quit row. Comings, goings and menus are not it
    private void noteKind(UUID uuid, String kind) {
        if (kind.equals("join") || kind.equals("quit") || kind.equals("menu")) return;
        if (joinedAt.containsKey(uuid)) lastKind.put(uuid, kind);
    }

    // Essence gained or spent, added up a player, minute and source
    public void essence(UUID uuid, long amount, String source) {
        long[] sums = essence.computeIfAbsent(new EssenceKey(uuid, currentMinute(), source), key -> new long[2]);
        if (amount > 0) sums[0] += amount;
        else {
            sums[1] -= amount;
            spentInMenu(uuid);
        }
    }

    public void mineReset(MetricStore.MineReset reset) {
        mines.add(reset);
    }

    private void spentInMenu(UUID uuid) {
        OpenMenu menu = openMenus.get(uuid);
        if (menu != null) menu.spent = true;
    }

    // Aurora's own menus (their holders are Aurora classes): how long each stays open, how
    // many clicks in it, and whether anything was bought, for menus opened and left
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMenuOpen(org.bukkit.event.inventory.InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        org.bukkit.inventory.InventoryHolder holder = event.getInventory().getHolder(false);
        if (holder == null || !holder.getClass().getName().startsWith("org.charky.aurora")) return;
        String title = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(event.getView().title()).trim();
        if (title.length() > 40) title = title.substring(0, 40);
        openMenus.put(player.getUniqueId(), new OpenMenu(title.isEmpty() ? holder.getClass().getSimpleName() : title));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMenuClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        OpenMenu menu = openMenus.get(event.getWhoClicked().getUniqueId());
        if (menu != null && event.getClickedInventory() == event.getView().getTopInventory()) menu.clicks++;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMenuClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        OpenMenu menu = openMenus.remove(event.getPlayer().getUniqueId());
        if (menu == null) return;
        record(event.getPlayer().getUniqueId(), "menu", null, Metrics.kv("name", menu.name,
                "seconds", (System.currentTimeMillis() - menu.opened) / 1000, "clicks", menu.clicks,
                "spent", menu.spent ? "yes" : "no"));
    }

    // Any moment worth keeping, from anywhere in the game (see Metrics). Main-thread only.
    // The Gauntlet's are recorded too, under gauntlet_ kinds: only the main game's minute
    // rows leave the Gauntlet out
    public void record(UUID uuid, String kind, String zone, String detail) {
        events.add(new MetricStore.Event(System.currentTimeMillis(), uuid, kind, zone, detail == null ? "" : detail));
        noteKind(uuid, kind);
    }

    // Who a player is for metric_players. Bedrock players come through Floodgate with IDs
    // whose first half is zeros
    private static MetricStore.PlayerSeen seen(Player player, boolean joined) {
        UUID uuid = player.getUniqueId();
        return new MetricStore.PlayerSeen(uuid, player.getName(), System.currentTimeMillis(), joined,
                uuid.getMostSignificantBits() == 0, player.getClientBrandName());
    }

    // The zone a player last did something in, null with none
    public String zoneOf(Player player) {
        return lastZone.get(player.getUniqueId());
    }

    public void gauntletRun(MetricStore.GauntletRunRow row) {
        runs.add(row);
    }

    public void gauntletFloor(MetricStore.GauntletFloorRow row) {
        floors.add(row);
    }

    private static void add(Bucket bucket, List<MenuItem> drops) {
        for (MenuItem drop : drops) bucket.gained.merge(drop.getId(), (long) drop.getAmount(), Long::sum);
    }

    private static String encode(Map<String, Long> gained) {
        return gained.entrySet().stream().map(entry -> entry.getKey() + ":" + entry.getValue())
                .collect(Collectors.joining("|"));
    }

    private static long currentMinute() {
        return System.currentTimeMillis() / 60_000;
    }

    // The player behind a hit, directly or with something they shot
    private static Player attacker(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    // What killed a player: the Aurora mob's id, killer=player for PvP, or the cause
    private String killer(EntityDamageEvent cause) {
        if (cause == null) return "unknown";
        if (cause instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity shooter) {
                damager = shooter;
            }
            if (damager instanceof Player) return "killer=player";
            MobData mob = registry.mobOf(damager);
            if (mob != null) return "killer=" + mob.id();
        }
        return "cause=" + cause.getCause().name().toLowerCase();
    }
}
