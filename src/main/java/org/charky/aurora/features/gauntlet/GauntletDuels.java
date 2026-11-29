package org.charky.aurora.features.gauntlet;

import org.charky.aurora.features.metrics.Metrics;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 1v1 duels in the Gauntlet: /gauntlet duel <player> sends a challenge, open for
// REQUEST_MS, that they accept or decline with a click. Both get their own copy of the
// duel arena and their setup, a countdown they stand still for, and fight by the PvP
// zone's rules. A blow that would kill ends it, as does leaving, /spawn (a forfeit) or
// the clock (duel_seconds, more health left wins). The winner takes rating from the
// loser (GauntletElo) and some Shards, never twice in a row from the same player. Both
// are back in the lobby with their setup
public class GauntletDuels implements Listener {
    public static final String WINS = "duel_wins";
    public static final String LOSSES = "duel_losses";
    public static final String RATING = "duel_rating";
    private static final long REQUEST_MS = 30_000;
    private static final int COUNTDOWN_SECONDS = 3;

    // The duel everyone gets without picking one
    static final String CLASSIC = "classic";

    private record Request(UUID from, long expires, String mode) {
    }

    private static final class Duel {
        final UUID a;
        final UUID b;
        final int slot;
        final GauntletExtras.DuelMode mode;
        // Blocks placed in a build duel, the only ones that can be broken
        final java.util.Set<org.bukkit.Location> placed = new HashSet<>();
        boolean fighting;
        long started;
        BukkitTask task;

        Duel(UUID a, UUID b, int slot, GauntletExtras.DuelMode mode) {
            this.a = a;
            this.b = b;
            this.slot = slot;
            this.mode = mode;
        }

        UUID other(UUID one) {
            return one.equals(a) ? b : a;
        }
    }

    private final Aurora plugin;
    private final GauntletManager manager;
    // Open challenges, by who was challenged
    private final Map<UUID, Request> requests = new HashMap<>();
    // Duels in progress, under both players
    private final Map<UUID, Duel> duels = new HashMap<>();
    // Who each winner was last paid for beating
    private final Map<UUID, UUID> lastPaid = new HashMap<>();

    public GauntletDuels(Aurora plugin, GauntletManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean inDuel(Player player) {
        return duels.containsKey(player.getUniqueId());
    }

    // Both in the same duel, past its countdown
    public boolean areDueling(Player one, Player two) {
        Duel duel = duels.get(one.getUniqueId());
        return duel != null && duel.fighting && duel == duels.get(two.getUniqueId());
    }

    public static int rating(GauntletProfile profile) {
        int rating = profile.stat(RATING);
        return rating == 0 ? GauntletElo.START : rating;
    }

    // The other duelist, null outside a duel
    public Player opponent(Player player) {
        Duel duel = duels.get(player.getUniqueId());
        return duel == null ? null : Bukkit.getPlayer(duel.other(player.getUniqueId()));
    }

    public void shutdown() {
        for (Duel duel : new HashSet<>(duels.values())) finish(duel, null, "the server stopped");
    }

    // ---- Modes ----

    // Every kind of duel, in the file's order
    List<GauntletExtras.DuelMode> modes() {
        return List.copyOf(manager.data().extras().duelModes().values());
    }

    // A kind of duel by id, Classic (or the first) for an unknown one, null with none at all
    GauntletExtras.DuelMode mode(String id) {
        Map<String, GauntletExtras.DuelMode> modes = manager.data().extras().duelModes();
        GauntletExtras.DuelMode mode = id == null ? null : modes.get(id.toLowerCase());
        if (mode == null) mode = modes.get(CLASSIC);
        if (mode == null && !modes.isEmpty()) mode = modes.values().iterator().next();
        return mode;
    }

    // The kind of duel a challenge waiting for the player is, null without one
    GauntletExtras.DuelMode challengeMode(Player player) {
        Request request = requests.get(player.getUniqueId());
        return request == null || request.expires() < System.currentTimeMillis() ? null : mode(request.mode());
    }

    // ---- Challenges ----

    String canDuel(Player player) {
        if (!manager.isHere(player)) return "Go to the Gauntlet first";
        if (manager.inRun(player)) return "Not during a run";
        if (inDuel(player)) return "Already in a duel";
        if (manager.isWatching(player)) return "Stop spectating first";
        if (manager.pvp() != null && manager.pvp().inZone(player)) return "Leave the PvP zone first";
        return null;
    }

    // Who challenged the player, null without a challenge still open
    Player challenger(Player player) {
        Request request = requests.get(player.getUniqueId());
        return request == null || request.expires() < System.currentTimeMillis() ? null : Bukkit.getPlayer(request.from());
    }

    // Null if the challenge was sent, otherwise why not
    public String challenge(Player from, Player to) {
        return challenge(from, to, CLASSIC);
    }

    // A challenge to one kind of duel. Null if it was sent, otherwise why not
    public String challenge(Player from, Player to, String modeId) {
        if (to == null) return "That player is not online";
        if (from.equals(to)) return "You can't duel yourself";
        String problem = canDuel(from);
        if (problem != null) return problem;
        if (canDuel(to) != null) return to.getName() + " can't duel right now";
        String missing = manager.arena().duelMissing();
        if (missing != null) return "Duels are not set up yet (" + missing + ")";
        GauntletExtras.DuelMode mode = mode(modeId);
        String kind = mode == null ? "" : mode.name() + " <reset><gray>";
        requests.put(to.getUniqueId(), new Request(from.getUniqueId(), System.currentTimeMillis() + REQUEST_MS,
                mode == null ? CLASSIC : mode.id()));
        TextUtils.send(from, "<gray>" + kind + "duel challenge sent to <white>" + to.getName() + "<gray>, it lasts " + REQUEST_MS / 1000 + " seconds");
        TextUtils.send(to, "<red><b>DUEL</b> <white>" + from.getName() + " <gray>(rating " + rating(manager.profile(from))
                + ") challenges you to a " + kind + "duel" + (mode == null ? "" : " (" + mode.description() + ")") + "! <click:run_command:'/gauntlet duel accept'><hover:show_text:'<gray>Fight them'><green><b>[ACCEPT]</b></hover></click> "
                + "<click:run_command:'/gauntlet duel decline'><hover:show_text:'<gray>Not now'><red><b>[DECLINE]</b></hover></click>");
        to.playSound(to.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
        return null;
    }

    public String accept(Player to) {
        Request request = requests.remove(to.getUniqueId());
        if (request == null || request.expires() < System.currentTimeMillis()) return "You have no duel challenge to accept";
        Player from = Bukkit.getPlayer(request.from());
        if (from == null) return "They are not online any more";
        String problem = canDuel(from);
        if (problem == null) problem = canDuel(to);
        if (problem != null) return "The duel can't start: " + problem;
        String missing = manager.arena().duelMissing();
        if (missing != null) return "Duels are not set up yet (" + missing + ")";
        start(from, to, mode(request.mode()));
        return null;
    }

    public String decline(Player to) {
        Request request = requests.remove(to.getUniqueId());
        if (request == null) return "You have no duel challenge";
        Player from = Bukkit.getPlayer(request.from());
        if (from != null) TextUtils.send(from, "<gray>" + to.getName() + " declined your duel");
        TextUtils.send(to, "<gray>Duel declined");
        return null;
    }

    public String forfeit(Player player) {
        Duel duel = duels.get(player.getUniqueId());
        if (duel == null) return "You are not in a duel";
        finish(duel, duel.other(player.getUniqueId()), player.getName() + " gave up");
        return null;
    }

    // ---- The fight ----

    private void start(Player a, Player b, GauntletExtras.DuelMode mode) {
        GauntletArena arena = manager.arena();
        int slot = arena.claimDuelSlot();
        arena.pasteDuel(slot);
        Duel duel = new Duel(a.getUniqueId(), b.getUniqueId(), slot, mode);
        duels.put(duel.a, duel);
        duels.put(duel.b, duel);
        ready(a, arena.duelSpawn(slot, 1), b, mode);
        ready(b, arena.duelSpawn(slot, 2), a, mode);

        int[] left = {COUNTDOWN_SECONDS};
        duel.task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (duels.get(duel.a) != duel) return;
            Player pa = Bukkit.getPlayer(duel.a), pb = Bukkit.getPlayer(duel.b);
            if (left[0] > 0) {
                for (Player p : new Player[]{pa, pb}) {
                    if (p == null) continue;
                    p.showTitle(Title.title(TextUtils.parse("<red><b>" + left[0]), TextUtils.parse("<gray>Get ready"),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(100))));
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                }
                left[0]--;
                return;
            }
            duel.task.cancel();
            duel.fighting = true;
            duel.started = System.currentTimeMillis();
            for (Player p : new Player[]{pa, pb}) {
                if (p == null) continue;
                p.showTitle(Title.title(TextUtils.parse("<red><b>FIGHT!"), TextUtils.parse(""),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(800), Duration.ofMillis(300))));
                p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 0.7f, 1.4f);
            }
            long seconds = (long) manager.data().setting("duel_seconds", 180);
            duel.task = plugin.getServer().getScheduler().runTaskLater(plugin, () -> timeUp(duel), seconds * 20);
        }, 20L, 20L);
    }

    private void ready(Player player, Location spawn, Player against, GauntletExtras.DuelMode mode) {
        player.closeInventory();
        manager.giveKit(player);
        if (mode != null) kit(player, mode);
        GauntletPlayers.heal(player);
        if (spawn != null) player.teleport(spawn);
        String kind = mode == null ? "<red><b>DUEL" : mode.name() + " <red><b>DUEL";
        player.showTitle(Title.title(TextUtils.parse(kind), TextUtils.parse("<gray>vs <white>" + against.getName())));
        TextUtils.send(player, kind + "</b> <gray>vs <white>" + against.getName() + " <gray>(rating "
                + rating(manager.profile(against)) + ")" + (mode != null && !mode.ranked() ? " <dark_gray>(unranked)" : "")
                + ". <white>/spawn</white> gives up");
    }

    // What a kind of duel changes in the setup: only the bow or the sword (the armour
    // stays), and the items it hands out on top. Everything goes when the setup comes back
    private void kit(Player player, GauntletExtras.DuelMode mode) {
        org.bukkit.inventory.PlayerInventory inventory = player.getInventory();
        if (!mode.weapons().equals("all")) {
            boolean kept = false;
            for (int slot = 0; slot < 36; slot++) {
                org.bukkit.inventory.ItemStack item = inventory.getItem(slot);
                if (item == null) continue;
                String gear = GauntletGear.gearId(item);
                if (mode.weapons().equals(gear)) kept = true;
                else inventory.setItem(slot, null);
            }
            inventory.setItemInOffHand(null);
            if (!kept) {
                GauntletData.Gear gear = manager.data().gear().get(mode.weapons());
                GauntletProfile profile = manager.profile(player);
                if (gear != null) {
                    int level = Math.max(0, profile.level(gear.id()));
                    org.bukkit.inventory.ItemStack weapon = GauntletGear.build(manager.registry(), gear, manager.data().level(level));
                    GauntletGear.markRunItem(weapon);
                    inventory.addItem(weapon);
                }
            }
        }
        for (Map.Entry<String, Integer> entry : mode.items()) {
            org.bukkit.inventory.ItemStack item = GauntletCarePackage.lootItem(entry.getKey(), entry.getValue());
            if (item == null) continue;
            GauntletGear.markRunItem(item);
            inventory.addItem(item);
        }
    }

    // ---- Build duels ----

    // In a build duel, blocks go down anywhere in the duelists' own arena, past the
    // rules that stop building everywhere else in the Gauntlet
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(org.bukkit.event.block.BlockPlaceEvent event) {
        Duel duel = duels.get(event.getPlayer().getUniqueId());
        if (duel == null || duel.mode == null || !duel.mode.build() || !duel.fighting) return;
        Location at = event.getBlock().getLocation();
        if (!manager.arena().isInDuelSlot(duel.slot, at)) return;
        event.setCancelled(false);
        event.setBuild(true);
        duel.placed.add(at);
    }

    // Only blocks placed in the duel can be broken, and they drop nothing
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(org.bukkit.event.block.BlockBreakEvent event) {
        Duel duel = duels.get(event.getPlayer().getUniqueId());
        if (duel == null || duel.mode == null || !duel.mode.build()) return;
        Location at = event.getBlock().getLocation();
        if (!duel.placed.remove(at)) return;
        event.setCancelled(false);
        event.setDropItems(false);
    }

    // The clock ran out: more health left wins, the same is a draw
    private void timeUp(Duel duel) {
        if (duels.get(duel.a) != duel) return;
        Player a = Bukkit.getPlayer(duel.a), b = Bukkit.getPlayer(duel.b);
        double ha = a == null ? 0 : share(a), hb = b == null ? 0 : share(b);
        UUID winner = Math.abs(ha - hb) < 0.01 ? null : ha > hb ? duel.a : duel.b;
        finish(duel, winner, "time ran out");
    }

    private static double share(Player player) {
        return player.getHealth() / GauntletPlayers.maxHealth(player);
    }

    // Rating, wins and losses, the winner's Shards, then both back in the lobby
    private void finish(Duel duel, UUID winner, String how) {
        if (duels.get(duel.a) != duel) return;
        duels.remove(duel.a);
        duels.remove(duel.b);
        if (duel.task != null) duel.task.cancel();
        manager.arena().clearDuelSlot(duel.slot);
        manager.arena().freeDuelSlot(duel.slot);
        String result = winner == null
                ? "<gray>The duel between <white>" + GauntletManager.nameOf(duel.a) + " <gray>and <white>"
                + GauntletManager.nameOf(duel.b) + " <gray>is a draw, " + how
                : recordWin(winner, duel.other(winner), how, duel.mode == null || duel.mode.ranked());
        Location lobby = manager.arena().lobby();
        if (lobby != null && lobby.getWorld() != null) {
            for (Player player : lobby.getWorld().getPlayers()) TextUtils.send(player, result);
        }
        long seconds = duel.started == 0 ? 0 : (System.currentTimeMillis() - duel.started) / 1000;
        for (UUID id : new UUID[]{duel.a, duel.b}) {
            Metrics.event(id, "gauntlet_duel", "gauntlet", Metrics.kv("mode", duel.mode == null ? CLASSIC : duel.mode.id(),
                    "opponent", duel.other(id), "result", winner == null ? "draw" : winner.equals(id) ? "win" : "loss",
                    "how", how, "seconds", seconds, "rating", rating(manager.profile(id))));
        }
        for (UUID id : new UUID[]{duel.a, duel.b}) sendBack(duel, id, winner, how, lobby);
    }

    // The ratings the chess way, wins and losses, the winner's Shards (never twice in a
    // row for beating the same player). The line the lobby is told
    private String recordWin(UUID winner, UUID loser, String how, boolean ranked) {
        GauntletProfile won = manager.profile(winner), lost = manager.profile(loser);
        int[] after = ranked ? GauntletElo.after(rating(won), rating(lost), manager.data().setting("duel_k", 32))
                : new int[]{rating(won), rating(lost)};
        int gain = after[0] - rating(won);
        if (ranked) {
            manager.setStat(winner, RATING, after[0]);
            manager.setStat(loser, RATING, after[1]);
        }
        manager.addStat(winner, WINS, 1);
        manager.addStat(loser, LOSSES, 1);
        Player winning = Bukkit.getPlayer(winner);
        if (!loser.equals(lastPaid.get(winner))) {
            lastPaid.put(winner, loser);
            int shards = (int) manager.data().setting("duel_win_shards", 10);
            if (winning != null) manager.giveShards(winning, shards);
            else {
                won.shards += shards;
                manager.save(winner);
            }
        }
        if (winning != null) manager.challenges().add(winning, "pvp_kills", 1);
        manager.weekly().pvpWin(winner);
        return "<gold>" + GauntletManager.nameOf(winner) + " <gray>beat <white>" + GauntletManager.nameOf(loser)
                + " <gray>in a duel, " + how + (ranked ? " <dark_gray>(" + after[0] + " +" + gain + " / " + after[1] + " -" + gain + ")" : "");
    }

    // A duelist's result on screen, then back in the lobby with their setup, and a rematch a click away
    private void sendBack(Duel duel, UUID id, UUID winner, String how, Location lobby) {
        Player player = Bukkit.getPlayer(id);
        if (player == null) return;
        boolean won = id.equals(winner);
        player.showTitle(Title.title(TextUtils.parse(winner == null ? "<gray><b>DRAW" : won ? "<gold><b>VICTORY" : "<red><b>DEFEAT"),
                TextUtils.parse("<gray>" + how)));
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
        GauntletPlayers.heal(player);
        if (manager.isHere(player) && lobby != null) player.teleport(lobby);
        manager.giveKit(player);
        String opponent = GauntletManager.nameOf(duel.other(id));
        String again = opponent + (duel.mode == null ? "" : " " + duel.mode.id());
        TextUtils.send(player, "<gray>Again? <click:run_command:'/gauntlet duel " + again + "'><hover:show_text:'<gray>Challenge "
                + opponent + " again'><gold><b>[REMATCH]</b></hover></click>");
    }

    // A blow that would kill ends the duel, a totem in hand still saves. Nothing hurts
    // during the countdown
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLethal(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Duel duel = duels.get(player.getUniqueId());
        if (duel == null) return;
        if (!duel.fighting) {
            event.setCancelled(true);
            return;
        }
        if (event.getFinalDamage() < player.getHealth() + player.getAbsorptionAmount()) return;
        PlayerInventory inventory = player.getInventory();
        if (inventory.getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING
                || inventory.getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) return;
        event.setCancelled(true);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_DEATH, 1f, 1f);
        finish(duel, duel.other(player.getUniqueId()), player.getName() + " fell");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        requests.remove(player.getUniqueId());
        Duel duel = duels.get(player.getUniqueId());
        if (duel != null) finish(duel, duel.other(player.getUniqueId()), player.getName() + " left");
    }

    // Standing still for the countdown
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Duel duel = duels.get(event.getPlayer().getUniqueId());
        if (duel == null || duel.fighting) return;
        Location from = event.getFrom(), to = event.getTo();
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            event.setTo(from.clone().setDirection(to.getDirection()));
        }
    }

    // Pearls and chorus fruit stay in the arena; any other way out gives up the duel
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        Duel duel = duels.get(player.getUniqueId());
        if (duel == null || manager.arena().isInDuelSlot(duel.slot, event.getTo())) return;
        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL || cause == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT
                || cause == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT) {
            event.setCancelled(true);
            return;
        }
        // Still on the way in, the first teleport to the spawn
        if (!duel.fighting && manager.arena().isInDuelSlot(duel.slot, event.getTo())) return;
        if (duel.fighting) finish(duel, duel.other(player.getUniqueId()), player.getName() + " left the arena");
    }

    // /spawn and /gauntlet leave give up the duel, a run can't start from one
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!inDuel(player)) return;
        String command = event.getMessage().toLowerCase().trim().replaceAll("\\s+", " ");
        if (command.equals("/spawn") || command.startsWith("/spawn ") || command.equals("/gauntlet leave")) {
            event.setCancelled(true);
            forfeit(player);
        } else if (command.startsWith("/gauntlet start")) {
            event.setCancelled(true);
            TextUtils.error(player, "Not during a duel");
        }
    }
}
