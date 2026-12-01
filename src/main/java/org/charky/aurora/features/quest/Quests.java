package org.charky.aurora.features.quest;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.data.Regions;
import org.charky.aurora.core.data.YamlLoader;
import org.charky.aurora.core.data.ZoneSources;
import org.charky.aurora.core.database.DailyQuestStore;
import org.charky.aurora.core.database.DailyQuestStore.DayState;
import org.charky.aurora.core.database.Database;
import org.charky.aurora.core.models.QuestDailyModel;
import org.charky.aurora.core.models.QuestMilestoneModel;
import org.charky.aurora.core.models.QuestRegionModel;
import org.charky.aurora.features.booster.Boosters;
import org.charky.aurora.features.cosmetic.CosmeticManager;
import org.charky.aurora.features.metrics.Metrics;
import org.charky.aurora.features.player.PlayerData;
import org.charky.aurora.features.player.PlayerManager;
import org.charky.aurora.features.player.ScoreboardManager;
import org.charky.aurora.features.spawner.MobData;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// Daily quests, lifetime milestones and the Reward Cart. Five dailies a day
// (quest_dailies.csv), one of each type shuffled over the slots: mine blocks, mine one
// block, kill mobs, kill one mob, play. The block or mob comes from the player's region,
// the Coins from its coins_per_minute (quest_regions.csv). Milestones
// (quest_milestones.csv) count blocks, mobs, minutes online and dailies done. Every
// reward waits in the Reward Cart (the chest minecart trader, or /quests) until
// collected. Days turn over at midnight server time; one free reroll a day
public class Quests implements Listener {
    public static final String[] TYPES = {"blocks", "one_block", "mobs", "one_mob", "playtime"};
    public static final String[] LINES = {"blocks", "mobs", "playtime", "dailies"};
    public static final int FREE_REROLLS = 1;
    private static final long MINUTE_TICKS = 20L * 60;

    private final Aurora plugin;
    private final DataRegistry registry;
    private final Database db;
    private final DailyQuestStore store;
    private final PlayerManager players;
    private final ScoreboardManager scoreboard;
    private final CosmeticManager cosmetics;
    private final Boosters boosters;

    private final Map<String, QuestDailyModel> dailyModels = new LinkedHashMap<>();
    private final Map<String, QuestMilestoneModel> milestoneModels = new LinkedHashMap<>();
    private final Map<String, QuestRegionModel> regionModels = new LinkedHashMap<>();

    // Online players only, loaded on join
    private final Map<UUID, Map<String, Daily>> dailies = new HashMap<>();
    private final Map<UUID, DayState> days = new HashMap<>();
    // line -> {count, tier paid}
    private final Map<UUID, Map<String, long[]>> lifetime = new HashMap<>();
    private final Map<UUID, List<CartReward>> carts = new HashMap<>();
    private BukkitTask task;

    public Quests(Aurora plugin, DataRegistry registry, Database db, DailyQuestStore store, PlayerManager players,
                  ScoreboardManager scoreboard, CosmeticManager cosmetics, Boosters boosters) {
        this.plugin = plugin;
        this.registry = registry;
        this.db = db;
        this.store = store;
        this.players = players;
        this.scoreboard = scoreboard;
        this.cosmetics = cosmetics;
        this.boosters = boosters;
        reload();
    }

    // The quest files, again on /refresh. Dailies already rolled keep what they ask and pay
    public void reload() {
        YamlLoader yaml = new YamlLoader(plugin);
        dailyModels.clear();
        dailyModels.putAll(yaml.load("quests/dailies.yml", QuestDailyModel.class));
        milestoneModels.clear();
        milestoneModels.putAll(yaml.load("quests/milestones.yml", QuestMilestoneModel.class));
        regionModels.clear();
        regionModels.putAll(yaml.load("quests/regions.yml", QuestRegionModel.class));
    }

    public void start() {
        for (Player player : plugin.getServer().getOnlinePlayers()) load(player);
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::minute, MINUTE_TICKS, MINUTE_TICKS);
    }

    public void shutdown() {
        if (task != null) task.cancel();
    }

    // ---- Loading ----

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        load(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        dailies.remove(uuid);
        days.remove(uuid);
        lifetime.remove(uuid);
        carts.remove(uuid);
    }

    private void load(Player player) {
        UUID uuid = player.getUniqueId();
        db.async(() -> {
            Map<String, Daily> loaded = store.loadDailies(uuid);
            DayState day = store.loadDay(uuid);
            Map<String, long[]> lines = store.loadLifetime(uuid);
            List<CartReward> cart = store.loadCart(uuid);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                dailies.put(uuid, loaded);
                if (day != null) days.put(uuid, day);
                lifetime.put(uuid, lines);
                carts.put(uuid, new ArrayList<>(cart));
                // Rolled once the profile (level, prestige) is in
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline()) return;
                    checkDay(player);
                    if (!cart(player).isEmpty()) {
                        player.sendMessage(TextUtils.parse("<gold><b>REWARD CART</b> <gray>You have <white>" + cart(player).size()
                                + "<gray> reward" + (cart(player).size() == 1 ? "" : "s") + " to collect, <white>/quests"));
                    }
                }, 40L);
            });
        });
    }

    private boolean loaded(Player player) {
        return dailies.containsKey(player.getUniqueId());
    }

    // ---- Days ----

    public static String today() {
        return LocalDate.now().toString();
    }

    // Until the next midnight, for the menu
    public static Duration untilReset() {
        LocalDateTime now = LocalDateTime.now();
        return Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay());
    }

    // A new day rolls new dailies. False while the player is still loading
    private boolean checkDay(Player player) {
        if (!loaded(player) || players.get(player) == null) return false;
        UUID uuid = player.getUniqueId();
        DayState day = days.get(uuid);
        String today = today();
        if (day != null && day.day().equals(today) && dailies.get(uuid).size() == slots().size()) return true;
        boolean fresh = day == null || !day.day().equals(today);
        if (fresh) {
            DayState next = new DayState(today, 0, false);
            days.put(uuid, next);
            db.async(() -> store.saveDay(uuid, next));
        }
        roll(player);
        if (fresh) {
            player.sendMessage(TextUtils.parse("<gold><b>QUESTS</b> <white>New dailies are in! <gray>See them in <white>/quests"));
        }
        return true;
    }

    // Every slot gets a new daily, the types shuffled over them
    private void roll(Player player) {
        UUID uuid = player.getUniqueId();
        List<String> types = new ArrayList<>(List.of(TYPES));
        Collections.shuffle(types);
        Map<String, Daily> rolled = new LinkedHashMap<>();
        int i = 0;
        for (Map.Entry<String, QuestDailyModel> slot : slots().entrySet()) {
            Daily daily = make(player, slot.getKey(), slot.getValue(), types.get(i++ % types.size()));
            rolled.put(slot.getKey(), daily);
            db.async(() -> store.saveDaily(uuid, daily));
        }
        dailies.put(uuid, rolled);
    }

    // A daily of a type for a slot. A block or mob type with nothing to pick in the
    // player's region falls back to plain blocks or mobs, and mobs to blocks
    private Daily make(Player player, String slot, QuestDailyModel model, String type) {
        String region = region(player);
        String target = null;
        if (type.equals("one_block")) {
            target = pick(blocksIn(player, region));
            if (target == null) type = "blocks";
        }
        if (type.equals("one_mob")) {
            target = pick(mobsIn(player, region));
            if (target == null) type = "mobs";
        }
        if (type.equals("mobs") && mobsIn(player, region).isEmpty()) type = "blocks";
        return new Daily(slot, today(), type, target, Math.max(1, model.goal(type)), 0, coinsFor(player, model), model.essence);
    }

    // coin_minutes worth of the player's region's coins_per_minute
    private double coinsFor(Player player, QuestDailyModel model) {
        QuestRegionModel rate = regionModels.get(region(player));
        return Math.round(model.coin_minutes * (rate == null ? 0 : rate.coins_per_minute) * 100) / 100.0;
    }

    private static String pick(List<String> options) {
        return options.isEmpty() ? null : options.get(ThreadLocalRandom.current().nextInt(options.size()));
    }

    // The region of the last zone the player has reached, by zones.csv order
    private String region(Player player) {
        PlayerData data = players.get(player);
        int level = data == null ? 0 : data.getLevel();
        int prestige = data == null ? 0 : data.getPrestige();
        Regions regions = registry.getRegions();
        String region = "origin_isles";
        for (String zone : regions.releasedZones()) {
            if (regions.reached(zone, level, prestige)) region = regions.of(zone);
        }
        return region;
    }

    // Zones of the region the player has reached, that have a mine (a boss room has none)
    private List<String> zonesIn(Player player, String region) {
        PlayerData data = players.get(player);
        int level = data == null ? 0 : data.getLevel();
        int prestige = data == null ? 0 : data.getPrestige();
        ZoneSources sources = registry.getZoneSources();
        return registry.getRegions().zonesOf(region).stream()
                .filter(zone -> registry.getRegions().reached(zone, level, prestige) && sources.hasMine(zone)).toList();
    }

    private List<String> blocksIn(Player player, String region) {
        List<String> blocks = new ArrayList<>();
        for (String zone : zonesIn(player, region)) {
            for (String block : registry.getZoneSources().blocksOfZone(zone)) {
                if (!blocks.contains(block)) blocks.add(block);
            }
        }
        return blocks;
    }

    private List<String> mobsIn(Player player, String region) {
        List<String> mobs = new ArrayList<>();
        for (String zone : zonesIn(player, region)) {
            for (String mob : registry.getZoneSources().mobsOfZone(zone)) {
                if (!mobs.contains(mob) && registry.hasMob(mob)) mobs.add(mob);
            }
        }
        return mobs;
    }

    // ---- Progress ----

    // Every block mined, from MineListener
    public void mined(Player player, String blockId) {
        progress(player, "blocks", null, 1);
        progress(player, "one_block", blockId, 1);
        count(player, "blocks", 1);
    }

    // Every Aurora mob killed, from MobDeathListener
    public void killed(Player player, String mobId) {
        progress(player, "mobs", null, 1);
        progress(player, "one_mob", mobId, 1);
        count(player, "mobs", 1);
    }

    // Each minute online counts towards playtime, AFK or not, and turns the day over
    private void minute() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (!checkDay(player)) continue;
            progress(player, "playtime", null, 1);
            count(player, "playtime", 1);
        }
    }

    private void progress(Player player, String type, String target, int amount) {
        Map<String, Daily> mine = dailies.get(player.getUniqueId());
        if (mine == null) return;
        // A day turned over while they mined: the old dailies stop counting
        if (!mine.isEmpty() && !mine.values().iterator().next().day.equals(today())) {
            checkDay(player);
            mine = dailies.get(player.getUniqueId());
        }
        for (Daily daily : mine.values()) {
            if (!daily.kind.equals(type) || (target != null && !target.equals(daily.target))) continue;
            if (daily.done()) continue;
            boolean finished = daily.add(amount);
            UUID uuid = player.getUniqueId();
            int now = daily.progress();
            // Saved now and then while it goes, always when it finishes
            if (finished || type.equals("playtime") || now % 25 == 0) db.async(() -> store.saveProgress(uuid, daily.slot, now));
            if (finished) finish(player, daily);
        }
    }

    private void finish(Player player, Daily daily) {
        QuestDailyModel slot = dailyModels.get(daily.slot);
        String title = (slot == null ? "Daily" : slot.name) + ": " + describe(daily);
        addToCart(player, new CartReward(UUID.randomUUID().toString(), System.currentTimeMillis(), title,
                daily.coins, daily.essence, null, null));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        player.sendMessage(TextUtils.parse("<gold><b>QUEST DONE</b> <white>" + describe(daily)
                + " <dark_gray>- <gray>collect it from the <white>Reward Cart <gray>(/quests)"));
        Metrics.event(player, "daily_done", daily.slot, daily.kind);
        count(player, "dailies", 1);

        UUID uuid = player.getUniqueId();
        DayState day = days.get(uuid);
        boolean all = dailies.get(uuid).values().stream().allMatch(Daily::done);
        if (all && day != null && !day.bonus()) {
            DayState paid = new DayState(day.day(), day.rerolls(), true);
            days.put(uuid, paid);
            db.async(() -> store.saveDay(uuid, paid));
            QuestDailyModel bonus = bonus();
            if (bonus != null) {
                String booster = pick(bonus.boosters.stream().filter(id -> registry.getBooster(id) != null).toList());
                addToCart(player, new CartReward(UUID.randomUUID().toString(), System.currentTimeMillis(), bonus.name,
                        coinsFor(player, bonus), bonus.essence, booster, null));
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1f);
                player.sendMessage(TextUtils.parse("<gradient:#F7971E:#FFD200><b>ALL DAILIES DONE</b></gradient> <gray>A bonus is in your <white>Reward Cart"));
            }
        }
    }

    // A lifetime count goes up, paying every milestone tier it passes
    private void count(Player player, String line, long amount) {
        Map<String, long[]> lines = lifetime.get(player.getUniqueId());
        if (lines == null) return;
        long[] state = lines.computeIfAbsent(line, k -> new long[]{0, 0});
        state[0] += amount;
        boolean changed = false;
        for (QuestMilestoneModel tier : tiers(line)) {
            if (tier.tier <= state[1] || state[0] < tier.target) continue;
            state[1] = tier.tier;
            changed = true;
            addToCart(player, new CartReward(UUID.randomUUID().toString(), System.currentTimeMillis(),
                    "Milestone: " + lineName(line) + " " + roman(tier.tier),
                    0, tier.essence, null, tier.cosmetic == null || tier.cosmetic.isBlank() ? null : tier.cosmetic));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
            player.sendMessage(TextUtils.parse("<gradient:#7F7FD5:#91EAE4><b>MILESTONE</b></gradient> <white>" + lineName(line) + " "
                    + roman(tier.tier) + " <dark_gray>- <gray>" + goalText(line, tier.target) + ", collect it from the <white>Reward Cart"));
        }
        UUID uuid = player.getUniqueId();
        long count = state[0];
        int tier = (int) state[1];
        // Blocks and mobs are saved every so often, the rest each time
        if (changed || line.equals("playtime") || line.equals("dailies") || count % 50 == 0) {
            db.async(() -> store.saveLifetime(uuid, line, count, tier));
        }
    }

    // Saves the counts since the last save, on quit and shutdown
    private void saveCounts(UUID uuid) {
        Map<String, long[]> lines = lifetime.get(uuid);
        Map<String, Daily> mine = dailies.get(uuid);
        if (lines != null) {
            lines.forEach((line, state) -> {
                long count = state[0];
                int tier = (int) state[1];
                db.async(() -> store.saveLifetime(uuid, line, count, tier));
            });
        }
        if (mine != null) {
            for (Daily daily : mine.values()) {
                int now = daily.progress();
                db.async(() -> store.saveProgress(uuid, daily.slot, now));
            }
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST)
    public void onQuitSave(PlayerQuitEvent event) {
        saveCounts(event.getPlayer().getUniqueId());
    }

    public void saveAll() {
        for (UUID uuid : lifetime.keySet()) saveCounts(uuid);
    }

    // ---- Rerolls ----

    public int rerollsLeft(Player player) {
        DayState day = days.get(player.getUniqueId());
        return Math.max(0, FREE_REROLLS - (day == null ? 0 : day.rerolls()));
    }

    // A new daily for a slot, of a type the others don't have today when one is free.
    // Null when it worked, otherwise why not
    public String reroll(Player player, String slot) {
        UUID uuid = player.getUniqueId();
        Map<String, Daily> mine = dailies.get(uuid);
        DayState day = days.get(uuid);
        if (mine == null || day == null || !mine.containsKey(slot)) return "Your quests are still loading";
        if (mine.get(slot).done()) return "That one is done already";
        if (rerollsLeft(player) <= 0) return "No rerolls left today, they come back at midnight";
        Daily old = mine.get(slot);
        List<String> types = new ArrayList<>(List.of(TYPES));
        types.remove(old.kind);
        Collections.shuffle(types);
        Daily daily = make(player, slot, dailyModels.get(slot), types.getFirst());
        mine.put(slot, daily);
        DayState used = new DayState(day.day(), day.rerolls() + 1, day.bonus());
        days.put(uuid, used);
        db.async(() -> {
            store.saveDaily(uuid, daily);
            store.saveDay(uuid, used);
        });
        Metrics.event(player, "daily_reroll", slot, daily.kind);
        return null;
    }

    // ---- Reward Cart ----

    public List<CartReward> cart(Player player) {
        return carts.getOrDefault(player.getUniqueId(), List.of());
    }

    private void addToCart(Player player, CartReward reward) {
        UUID uuid = player.getUniqueId();
        carts.computeIfAbsent(uuid, k -> new ArrayList<>()).add(reward);
        db.async(() -> store.addToCart(uuid, reward));
    }

    // Pays one reward out of the cart. False if it was not there
    public boolean collect(Player player, String id) {
        List<CartReward> cart = carts.get(player.getUniqueId());
        if (cart == null) return false;
        CartReward reward = cart.stream().filter(each -> each.id().equals(id)).findFirst().orElse(null);
        if (reward == null || !cart.remove(reward)) return false;
        db.async(() -> store.removeFromCart(reward.id()));

        if (reward.coins() > 0) players.addCoins(player, reward.coins());
        if (reward.essence() > 0) {
            players.addEssence(player, reward.essence());
            Metrics.essence(player, reward.essence(), "quest");
        }
        if (reward.booster() != null) boosters.give(player, reward.booster(), 1);
        if (reward.cosmetic() != null) cosmetics.give(player.getUniqueId(), reward.cosmetic());
        scoreboard.updateBoard(player);
        player.sendMessage(TextUtils.parse("<gold><b>COLLECTED</b> <white>" + reward.title() + " <dark_gray>- " + payText(reward)));
        return true;
    }

    // Every reward in the cart. How many it paid
    public int collectAll(Player player) {
        int paid = 0;
        for (CartReward reward : List.copyOf(cart(player))) {
            if (collect(player, reward.id())) paid++;
        }
        return paid;
    }

    // ---- For the menus ----

    public Map<String, Daily> dailies(Player player) {
        checkDay(player);
        return dailies.getOrDefault(player.getUniqueId(), Map.of());
    }

    public boolean bonusPaid(Player player) {
        DayState day = days.get(player.getUniqueId());
        return day != null && day.bonus();
    }

    public QuestDailyModel slotModel(String slot) {
        return dailyModels.get(slot);
    }

    // The daily slots in order, without the bonus
    public Map<String, QuestDailyModel> slots() {
        Map<String, QuestDailyModel> slots = new LinkedHashMap<>();
        dailyModels.forEach((id, model) -> {
            if (!model.bonus()) slots.put(id, model);
        });
        return slots;
    }

    public QuestDailyModel bonus() {
        return dailyModels.values().stream().filter(QuestDailyModel::bonus).findFirst().orElse(null);
    }

    public long lifetimeCount(Player player, String line) {
        long[] state = lifetime.getOrDefault(player.getUniqueId(), Map.of()).get(line);
        return state == null ? 0 : state[0];
    }

    public int tierPaid(Player player, String line) {
        long[] state = lifetime.getOrDefault(player.getUniqueId(), Map.of()).get(line);
        return state == null ? 0 : (int) state[1];
    }

    public List<QuestMilestoneModel> tiers(String line) {
        return milestoneModels.values().stream().filter(tier -> line.equals(tier.line))
                .sorted((a, b) -> Integer.compare(a.tier, b.tier)).toList();
    }

    // "Mine 500 blocks", "Mine 150 Coal Ore", "Kill 20 Chickens", "Play for 30 minutes"
    public String describe(Daily daily) {
        return switch (daily.kind) {
            case "blocks" -> "Mine " + String.format("%,d", daily.goal) + " blocks";
            case "one_block" -> "Mine " + String.format("%,d", daily.goal) + " " + blockName(daily.target);
            case "mobs" -> "Kill " + String.format("%,d", daily.goal) + " mobs";
            case "one_mob" -> "Kill " + String.format("%,d", daily.goal) + " " + mobName(daily.target);
            case "playtime" -> "Play for " + timeText(daily.goal);
            default -> daily.kind;
        };
    }

    public static String payText(CartReward reward) {
        List<String> parts = new ArrayList<>();
        if (reward.coins() > 0) parts.add("<#FFD84D>" + Style.coins(reward.coins()) + " ⛃");
        if (reward.essence() > 0) parts.add("<aqua>" + reward.essence() + " Essence");
        if (reward.booster() != null) parts.add("<#FFE14D>a booster");
        if (reward.cosmetic() != null) parts.add("<light_purple>a suffix");
        return parts.isEmpty() ? "<gray>nothing" : String.join("<gray>, ", parts);
    }

    public String boosterName(String id) {
        return registry.getBooster(id) == null ? id : registry.getBooster(id).name;
    }

    private String blockName(String blockId) {
        return blockId == null ? "blocks" : title(blockId);
    }

    private String mobName(String mobId) {
        MobData mob = mobId == null ? null : registry.getMob(mobId);
        if (mob == null || mob.displayName() == null) return mobId == null ? "mobs" : title(mobId);
        return PlainTextComponentSerializer.plainText().serialize(mob.displayName());
    }

    private static String title(String id) {
        StringBuilder out = new StringBuilder();
        for (String word : id.split("_")) {
            if (word.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }

    public static String lineName(String line) {
        return switch (line) {
            case "blocks" -> "Miner";
            case "mobs" -> "Slayer";
            case "playtime" -> "Veteran";
            case "dailies" -> "Devoted";
            default -> line;
        };
    }

    public static String goalText(String line, long target) {
        return switch (line) {
            case "blocks" -> "Mine " + String.format("%,d", target) + " blocks";
            case "mobs" -> "Kill " + String.format("%,d", target) + " mobs";
            case "playtime" -> "Play for " + timeText(target);
            case "dailies" -> "Finish " + String.format("%,d", target) + " dailies";
            default -> String.valueOf(target);
        };
    }

    public static String timeText(long minutes) {
        if (minutes < 60) return minutes + " minute" + (minutes == 1 ? "" : "s");
        long hours = minutes / 60;
        long rest = minutes % 60;
        return String.format("%,d", hours) + " hour" + (hours == 1 ? "" : "s") + (rest > 0 ? " " + rest + " min" : "");
    }

    public static String roman(int tier) {
        String[] numerals = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return tier >= 0 && tier < numerals.length ? numerals[tier] : String.valueOf(tier);
    }

    // For /aurora reset
    public void reset(Player player) {
        UUID uuid = player.getUniqueId();
        dailies.remove(uuid);
        days.remove(uuid);
        lifetime.remove(uuid);
        carts.remove(uuid);
        db.async(() -> store.removeAll(uuid));
        load(player);
    }
}
