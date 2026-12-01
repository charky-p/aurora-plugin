package org.charky.aurora.core.database;

import org.charky.aurora.features.booster.Boosters;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Boosters players own (player_boosters), their own ones that are on (player_active_boosts)
// and the global ones that are on (global_boosts)
public class BoosterStore {
    private final Database db;

    public BoosterStore(Database db) {
        this.db = db;
    }

    // uuid -> booster id -> how many
    public Map<UUID, Map<String, Integer>> loadOwned() {
        Map<UUID, Map<String, Integer>> owned = new HashMap<>();
        db.query("SELECT * FROM player_boosters WHERE count > 0", pst -> {}, rs -> owned
                .computeIfAbsent(UUID.fromString(rs.getString("uuid")), k -> new HashMap<>())
                .put(rs.getString("booster"), rs.getInt("count")));
        return owned;
    }

    // uuid -> stat -> the booster on
    public Map<UUID, Map<String, Boosters.Personal>> loadPersonal() {
        Map<UUID, Map<String, Boosters.Personal>> active = new HashMap<>();
        db.query("SELECT * FROM player_active_boosts WHERE remaining_ms > 0", pst -> {}, rs -> active
                .computeIfAbsent(UUID.fromString(rs.getString("uuid")), k -> new HashMap<>())
                .put(rs.getString("stat"), new Boosters.Personal(rs.getDouble("amount"), rs.getLong("remaining_ms"))));
        return active;
    }

    // stat -> the global booster on
    public Map<String, Boosters.Global> loadGlobal() {
        Map<String, Boosters.Global> active = new HashMap<>();
        long now = System.currentTimeMillis();
        db.query("SELECT * FROM global_boosts WHERE ends_at > ?", pst -> pst.setLong(1, now), rs -> active
                .put(rs.getString("stat"), new Boosters.Global(rs.getDouble("amount"), rs.getLong("ends_at"), rs.getString("activator"))));
        return active;
    }

    public void saveOwned(UUID uuid, String booster, int count) {
        db.async(() -> {
            if (count <= 0) {
                db.update("DELETE FROM player_boosters WHERE uuid = ? AND booster = ?", pst -> {
                    pst.setString(1, uuid.toString());
                    pst.setString(2, booster);
                });
                return;
            }
            db.update("""
                    INSERT INTO player_boosters (uuid, booster, count) VALUES (?, ?, ?)
                    ON CONFLICT(uuid, booster) DO UPDATE SET count = excluded.count""", pst -> {
                pst.setString(1, uuid.toString());
                pst.setString(2, booster);
                pst.setInt(3, count);
            });
        });
    }

    // Writes every personal booster of a player as it stands, dropping the ones that ran out
    public void savePersonal(UUID uuid, Map<String, Boosters.Personal> active) {
        Map<String, Boosters.Personal> copy = Map.copyOf(active);
        db.async(() -> db.transaction(conn -> {
            Database.execute(conn, "DELETE FROM player_active_boosts WHERE uuid = ?", pst -> pst.setString(1, uuid.toString()));
            for (Map.Entry<String, Boosters.Personal> entry : copy.entrySet()) {
                if (entry.getValue().remainingMs() <= 0) continue;
                Database.execute(conn, "INSERT INTO player_active_boosts (uuid, stat, amount, remaining_ms) VALUES (?, ?, ?, ?)", pst -> {
                    pst.setString(1, uuid.toString());
                    pst.setString(2, entry.getKey());
                    pst.setDouble(3, entry.getValue().amount());
                    pst.setLong(4, entry.getValue().remainingMs());
                });
            }
        }));
    }

    public void saveGlobal(String stat, Boosters.Global global) {
        db.async(() -> db.update("""
                INSERT INTO global_boosts (stat, amount, ends_at, activator) VALUES (?, ?, ?, ?)
                ON CONFLICT(stat) DO UPDATE SET amount = excluded.amount, ends_at = excluded.ends_at,
                activator = excluded.activator""", pst -> {
            pst.setString(1, stat);
            pst.setDouble(2, global.amount());
            pst.setLong(3, global.endsAt());
            pst.setString(4, global.activator());
        }));
    }
}
