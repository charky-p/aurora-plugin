package org.charky.aurora.core.database;

import java.util.ArrayList;
import java.util.List;

// The automine table: every block placed beside a mine that mines itself while looked
// at, with the blocks.csv block it pays as
public class AutoMineStore {
    public record Spot(String world, int x, int y, int z, String block) {
    }

    private final Database db;

    public AutoMineStore(Database db) {
        this.db = db;
    }

    public List<Spot> loadAll() {
        List<Spot> spots = new ArrayList<>();
        db.query("SELECT * FROM automine", pst -> {}, rs -> spots.add(new Spot(rs.getString("world"),
                rs.getInt("x"), rs.getInt("y"), rs.getInt("z"), rs.getString("block"))));
        return spots;
    }

    public void save(Spot spot) {
        db.update("INSERT OR REPLACE INTO automine (world, x, y, z, block) VALUES (?, ?, ?, ?, ?)", pst -> {
            pst.setString(1, spot.world());
            pst.setInt(2, spot.x());
            pst.setInt(3, spot.y());
            pst.setInt(4, spot.z());
            pst.setString(5, spot.block());
        });
    }

    public void remove(String world, int x, int y, int z) {
        db.update("DELETE FROM automine WHERE world = ? AND x = ? AND y = ? AND z = ?", pst -> {
            pst.setString(1, world);
            pst.setInt(2, x);
            pst.setInt(3, y);
            pst.setInt(4, z);
        });
    }
}
