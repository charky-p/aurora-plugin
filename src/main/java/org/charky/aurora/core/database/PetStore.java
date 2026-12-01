package org.charky.aurora.core.database;

import org.charky.aurora.features.wisp.OwnedPet;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

// Every pet each player owns (player_pets, one row a pet, several of one kind allowed)
// and how far each player's wisp is upgraded (player_wisp)
public class PetStore {
    private final Database db;

    public PetStore(Database db) {
        this.db = db;
    }

    public Map<UUID, List<OwnedPet>> loadPets() {
        Map<UUID, List<OwnedPet>> pets = new HashMap<>();
        db.query("SELECT * FROM player_pets ORDER BY id", pst -> {}, rs -> pets
                .computeIfAbsent(UUID.fromString(rs.getString("uuid")), k -> new ArrayList<>())
                .add(new OwnedPet(rs.getInt("id"), rs.getString("pet"), rs.getString("rarity"), rs.getInt("level"),
                        rs.getLong("xp"), rs.getInt("slot"))));
        return pets;
    }

    // uuid -> {slots level, speed level}
    public Map<UUID, int[]> loadWisps() {
        Map<UUID, int[]> wisps = new HashMap<>();
        db.query("SELECT * FROM player_wisp", pst -> {}, rs -> wisps.put(UUID.fromString(rs.getString("uuid")),
                new int[]{rs.getInt("slots"), rs.getInt("speed")}));
        return wisps;
    }

    // The new pet's id, -1 if the insert failed
    public int add(UUID uuid, String pet, String rarity) {
        int[] id = {-1};
        try {
            db.runTransaction(conn -> {
                Database.execute(conn, "INSERT INTO player_pets (uuid, pet, rarity, level, xp, slot) VALUES (?, ?, ?, 1, 0, -1)", pst -> {
                    pst.setString(1, uuid.toString());
                    pst.setString(2, pet);
                    pst.setString(3, rarity);
                });
                try (PreparedStatement pst = conn.prepareStatement("SELECT last_insert_rowid()");
                     ResultSet rs = pst.executeQuery()) {
                    if (rs.next()) id[0] = rs.getInt(1);
                }
            });
        } catch (SQLException e) {
            db.logger().log(Level.SEVERE, "Could not save pet '" + pet + "'", e);
        }
        return id[0];
    }

    public void save(OwnedPet pet) {
        int level = pet.level(), slot = pet.slot(), id = pet.id();
        long xp = pet.xp();
        db.async(() -> db.update("UPDATE player_pets SET level = ?, xp = ?, slot = ? WHERE id = ?", pst -> {
            pst.setInt(1, level);
            pst.setLong(2, xp);
            pst.setInt(3, slot);
            pst.setInt(4, id);
        }));
    }

    public void remove(int id) {
        db.async(() -> db.update("DELETE FROM player_pets WHERE id = ?", pst -> pst.setInt(1, id)));
    }

    public void saveWisp(UUID uuid, int slots, int speed) {
        db.async(() -> db.update("""
                INSERT INTO player_wisp (uuid, slots, speed) VALUES (?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET slots = excluded.slots, speed = excluded.speed""", pst -> {
            pst.setString(1, uuid.toString());
            pst.setInt(2, slots);
            pst.setInt(3, speed);
        }));
    }
}
