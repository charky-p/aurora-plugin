package org.charky.aurora.core.database;

import org.charky.aurora.features.quest.CartReward;
import org.charky.aurora.features.quest.Daily;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// The daily quests (quest_daily, quest_day), the milestone counts (quest_lifetime) and
// the Reward Cart (reward_cart). Loaded per player on join, off the main thread
public class DailyQuestStore {
    private final Database db;

    public DailyQuestStore(Database db) {
        this.db = db;
    }

    // ---- Dailies ----

    public Map<String, Daily> loadDailies(UUID uuid) {
        Map<String, Daily> dailies = new LinkedHashMap<>();
        db.query("SELECT * FROM quest_daily WHERE uuid = ? ORDER BY slot", pst -> pst.setString(1, uuid.toString()),
                rs -> dailies.put(rs.getString("slot"), new Daily(rs.getString("slot"), rs.getString("day"),
                        rs.getString("kind"), rs.getString("target"), rs.getInt("goal"), rs.getInt("progress"),
                        rs.getDouble("coins"), rs.getInt("essence"))));
        return dailies;
    }

    public void saveDaily(UUID uuid, Daily daily) {
        db.update("INSERT INTO quest_daily (uuid, slot, day, kind, target, goal, progress, coins, essence) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(uuid, slot) DO UPDATE SET day = excluded.day, "
                + "kind = excluded.kind, target = excluded.target, goal = excluded.goal, progress = excluded.progress, "
                + "coins = excluded.coins, essence = excluded.essence", pst -> {
            pst.setString(1, uuid.toString());
            pst.setString(2, daily.slot);
            pst.setString(3, daily.day);
            pst.setString(4, daily.kind);
            pst.setString(5, daily.target);
            pst.setInt(6, daily.goal);
            pst.setInt(7, daily.progress());
            pst.setDouble(8, daily.coins);
            pst.setInt(9, daily.essence);
        });
    }

    public void saveProgress(UUID uuid, String slot, int progress) {
        db.update("UPDATE quest_daily SET progress = ? WHERE uuid = ? AND slot = ?", pst -> {
            pst.setInt(1, progress);
            pst.setString(2, uuid.toString());
            pst.setString(3, slot);
        });
    }

    // The day's state: day, rerolls used, bonus paid (0 or 1). Null before the first day
    public DayState loadDay(UUID uuid) {
        DayState[] state = {null};
        db.query("SELECT * FROM quest_day WHERE uuid = ?", pst -> pst.setString(1, uuid.toString()),
                rs -> state[0] = new DayState(rs.getString("day"), rs.getInt("rerolls"), rs.getInt("bonus") == 1));
        return state[0];
    }

    public void saveDay(UUID uuid, DayState state) {
        db.update("INSERT INTO quest_day (uuid, day, rerolls, bonus) VALUES (?, ?, ?, ?) ON CONFLICT(uuid) "
                + "DO UPDATE SET day = excluded.day, rerolls = excluded.rerolls, bonus = excluded.bonus", pst -> {
            pst.setString(1, uuid.toString());
            pst.setString(2, state.day());
            pst.setInt(3, state.rerolls());
            pst.setInt(4, state.bonus() ? 1 : 0);
        });
    }

    public record DayState(String day, int rerolls, boolean bonus) {
    }

    // ---- Milestones ----

    // line -> {count, tier paid}
    public Map<String, long[]> loadLifetime(UUID uuid) {
        Map<String, long[]> lines = new HashMap<>();
        db.query("SELECT * FROM quest_lifetime WHERE uuid = ?", pst -> pst.setString(1, uuid.toString()),
                rs -> lines.put(rs.getString("line"), new long[]{rs.getLong("count"), rs.getInt("tier")}));
        return lines;
    }

    public void saveLifetime(UUID uuid, String line, long count, int tier) {
        db.update("INSERT INTO quest_lifetime (uuid, line, count, tier) VALUES (?, ?, ?, ?) ON CONFLICT(uuid, line) "
                + "DO UPDATE SET count = excluded.count, tier = excluded.tier", pst -> {
            pst.setString(1, uuid.toString());
            pst.setString(2, line);
            pst.setLong(3, count);
            pst.setInt(4, tier);
        });
    }

    // ---- Reward Cart ----

    public List<CartReward> loadCart(UUID uuid) {
        List<CartReward> cart = new ArrayList<>();
        db.query("SELECT * FROM reward_cart WHERE uuid = ? ORDER BY created", pst -> pst.setString(1, uuid.toString()),
                rs -> cart.add(new CartReward(rs.getString("id"), rs.getLong("created"), rs.getString("title"),
                        rs.getDouble("coins"), rs.getInt("essence"), rs.getString("booster"), rs.getString("cosmetic"))));
        return cart;
    }

    public void addToCart(UUID uuid, CartReward reward) {
        db.update("INSERT INTO reward_cart (id, uuid, created, title, coins, essence, booster, cosmetic) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", pst -> {
            pst.setString(1, reward.id());
            pst.setString(2, uuid.toString());
            pst.setLong(3, reward.created());
            pst.setString(4, reward.title());
            pst.setDouble(5, reward.coins());
            pst.setInt(6, reward.essence());
            pst.setString(7, reward.booster());
            pst.setString(8, reward.cosmetic());
        });
    }

    public void removeFromCart(String id) {
        db.update("DELETE FROM reward_cart WHERE id = ?", pst -> pst.setString(1, id));
    }

    // For /aurora reset: every quest, milestone and reward of theirs
    public void removeAll(UUID uuid) {
        for (String table : List.of("quest_daily", "quest_day", "quest_lifetime", "reward_cart")) {
            db.update("DELETE FROM " + table + " WHERE uuid = ?", pst -> pst.setString(1, uuid.toString()));
        }
    }
}
