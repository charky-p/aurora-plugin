package org.charky.aurora.core.database;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// Each player's prestige tokens and the prestige upgrades bought with them
// (player_prestige, upgrades as id:level|id:level)
public class PrestigeStore {
    private final Database db;

    public record Saved(int tokens, Map<String, Integer> upgrades) {
    }

    public PrestigeStore(Database db) {
        this.db = db;
    }

    public Map<UUID, Saved> loadAll() {
        Map<UUID, Saved> all = new HashMap<>();
        db.query("SELECT * FROM player_prestige", pst -> {}, rs -> all.put(UUID.fromString(rs.getString("uuid")),
                new Saved(rs.getInt("tokens"), parse(rs.getString("upgrades")))));
        return all;
    }

    public void save(UUID uuid, int tokens, Map<String, Integer> upgrades) {
        String text = join(upgrades);
        db.async(() -> db.update("""
                INSERT INTO player_prestige (uuid, tokens, upgrades) VALUES (?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET tokens = excluded.tokens, upgrades = excluded.upgrades""", pst -> {
            pst.setString(1, uuid.toString());
            pst.setInt(2, tokens);
            pst.setString(3, text);
        }));
    }

    public void delete(UUID uuid) {
        db.async(() -> db.update("DELETE FROM player_prestige WHERE uuid = ?", pst -> pst.setString(1, uuid.toString())));
    }

    static Map<String, Integer> parse(String text) {
        Map<String, Integer> upgrades = new LinkedHashMap<>();
        if (text == null || text.isBlank()) return upgrades;
        for (String part : text.split("\\|")) {
            String[] pair = part.split(":");
            if (pair.length != 2) continue;
            try {
                upgrades.put(pair[0], Integer.parseInt(pair[1]));
            } catch (NumberFormatException ignored) {
                // A broken entry is dropped, the rest still load
            }
        }
        return upgrades;
    }

    static String join(Map<String, Integer> upgrades) {
        StringBuilder text = new StringBuilder();
        upgrades.forEach((id, level) -> {
            if (!text.isEmpty()) text.append('|');
            text.append(id).append(':').append(level);
        });
        return text.toString();
    }
}
