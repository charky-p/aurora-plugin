package org.charky.aurora.core.database;

import java.io.File;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

// The play metrics, in a file of their own (metrics.db) so deploys that merge mines.db
// never carry them and the file can be downloaded or wiped on its own. Write only:
// scripts/metrics/ reads it
//
// metric_minutes: one row a player, minute and zone they did something in, what they did
// that minute and the gear and level they did it with
// metric_events: one row a moment worth a timestamp (join, quit, upgrade, zone maxed, death)
public class MetricStore {
    private static final List<String> TABLES = List.of(
            "CREATE TABLE IF NOT EXISTS metric_minutes (" +
                    "uuid TEXT NOT NULL, " +
                    // Minutes since 1970 (UTC), so * 60 is a unix time
                    "minute INTEGER NOT NULL, " +
                    "zone TEXT NOT NULL, " +
                    // Seconds of the minute with an action in them, counted in 5 second slots
                    "active_seconds INTEGER, " +
                    "blocks INTEGER, " +
                    "kills INTEGER, " +
                    "deaths INTEGER, " +
                    // Swings at a block, or kills of a mob, with too little Fortune or Looting
                    "gated INTEGER, " +
                    // What went into the backpack: id:amount|id:amount, an id can repeat
                    "gained TEXT, " +
                    "level INTEGER, " +
                    "realm TEXT, " +
                    // Every tool stat the player has in that realm: pick.fortune=12|sword.looting=3
                    "gear TEXT, " +
                    "PRIMARY KEY (uuid, minute, zone))",

            "CREATE TABLE IF NOT EXISTS metric_events (" +
                    // Milliseconds since 1970
                    "time INTEGER NOT NULL, " +
                    "uuid TEXT NOT NULL, " +
                    "kind TEXT NOT NULL, " +
                    "zone TEXT, " +
                    "detail TEXT)",

            "CREATE INDEX IF NOT EXISTS metric_events_kind ON metric_events (kind, time)",
            "CREATE INDEX IF NOT EXISTS metric_events_player ON metric_events (uuid, time)"
    );

    public record Minute(UUID uuid, long minute, String zone, int activeSeconds, int blocks, int kills, int deaths,
                         int gated, String gained, int level, String realm, String gear) {
    }

    public record Event(long time, UUID uuid, String kind, String zone, String detail) {
    }

    private final Database db;

    public MetricStore(File folder, Logger logger) {
        this.db = new Database(new File(folder, "metrics.db"), logger);
    }

    public void open() throws SQLException {
        db.connect();
        for (String table : TABLES) db.update(table, pst -> {});
    }

    // Lets the queued writes finish, then closes the file
    public void close() throws SQLException {
        db.close();
    }

    // Both lists in one transaction on the database thread. A minute already written
    // (a restart inside the minute) adds up, the gained lists are joined
    public void writeAsync(List<Minute> minutes, List<Event> events) {
        if (minutes.isEmpty() && events.isEmpty()) return;
        db.async(() -> db.transaction(conn -> {
            for (Minute row : minutes) {
                Database.execute(conn, """
                        INSERT INTO metric_minutes (uuid, minute, zone, active_seconds, blocks, kills, deaths, gated,
                            gained, level, realm, gear)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (uuid, minute, zone) DO UPDATE SET
                            active_seconds = MIN(60, active_seconds + excluded.active_seconds),
                            blocks = blocks + excluded.blocks,
                            kills = kills + excluded.kills,
                            deaths = deaths + excluded.deaths,
                            gated = gated + excluded.gated,
                            gained = CASE WHEN gained = '' THEN excluded.gained
                                          WHEN excluded.gained = '' THEN gained
                                          ELSE gained || '|' || excluded.gained END,
                            level = excluded.level,
                            gear = excluded.gear
                        """, pst -> {
                    pst.setString(1, row.uuid().toString());
                    pst.setLong(2, row.minute());
                    pst.setString(3, row.zone());
                    pst.setInt(4, row.activeSeconds());
                    pst.setInt(5, row.blocks());
                    pst.setInt(6, row.kills());
                    pst.setInt(7, row.deaths());
                    pst.setInt(8, row.gated());
                    pst.setString(9, row.gained());
                    pst.setInt(10, row.level());
                    pst.setString(11, row.realm());
                    pst.setString(12, row.gear());
                });
            }
            for (Event event : events) {
                Database.execute(conn, "INSERT INTO metric_events (time, uuid, kind, zone, detail) VALUES (?, ?, ?, ?, ?)", pst -> {
                    pst.setLong(1, event.time());
                    pst.setString(2, event.uuid().toString());
                    pst.setString(3, event.kind());
                    pst.setString(4, event.zone());
                    pst.setString(5, event.detail());
                });
            }
        }));
    }
}
