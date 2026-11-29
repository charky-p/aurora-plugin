package org.charky.aurora.core.database;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

// metrics.db against a real SQLite file, read back the way scripts/metrics/ reads it
class MetricStoreTest {
    @TempDir
    File dir;

    @Test
    void aMinuteWrittenTwiceAddsUp() throws Exception {
        UUID uuid = UUID.randomUUID();
        MetricStore store = new MetricStore(dir, Logger.getLogger("MetricStoreTest"));
        store.open();
        // A restart inside the minute writes it in two halves
        store.writeAsync(List.of(new MetricStore.Minute(uuid, 100, "cobble", 40, 30, 0, 0, 2, "cobblestone:30", 3, "overworld", "pick.fortune=1", 100, 5)),
                List.of(new MetricStore.Event(1000, uuid, "upgrade", "cobble", "pick.fortune=1 cost=cobblestone:5")));
        store.writeAsync(List.of(new MetricStore.Minute(uuid, 100, "cobble", 40, 10, 1, 1, 0, "cobblestone:12", 4, "overworld", "pick.fortune=2", 120, 9)),
                List.of());
        store.close();

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + new File(dir, "metrics.db").getAbsolutePath());
             Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT * FROM metric_minutes")) {
                assertTrue(rs.next());
                assertEquals(60, rs.getInt("active_seconds"));
                assertEquals(40, rs.getInt("blocks"));
                assertEquals(1, rs.getInt("kills"));
                assertEquals(1, rs.getInt("deaths"));
                assertEquals(2, rs.getInt("gated"));
                assertEquals("cobblestone:30|cobblestone:12", rs.getString("gained"));
                assertEquals(4, rs.getInt("level"));
                assertEquals("pick.fortune=2", rs.getString("gear"));
                assertFalse(rs.next());
            }
            try (ResultSet rs = st.executeQuery("SELECT * FROM metric_events")) {
                assertTrue(rs.next());
                assertEquals("upgrade", rs.getString("kind"));
                assertEquals(uuid.toString(), rs.getString("uuid"));
            }
        }
    }

    @Test
    void opensTwice() throws Exception {
        // Every startup creates the tables against an existing file
        MetricStore first = new MetricStore(dir, Logger.getLogger("MetricStoreTest"));
        first.open();
        first.close();
        MetricStore again = new MetricStore(dir, Logger.getLogger("MetricStoreTest"));
        assertDoesNotThrow(again::open);
        again.close();
    }

    @Test
    void gauntletRunsFloorsAndPresenceAreWritten() throws Exception {
        UUID uuid = UUID.randomUUID();
        MetricStore store = new MetricStore(dir, Logger.getLogger("MetricStoreTest"));
        store.open();
        store.writeAsync(new MetricStore.Batch(List.of(), List.of(),
                List.of(new MetricStore.GauntletRunRow("run-1", uuid, 1000, 61000, 1, 12, 11, 8, 1, 0, 2, "died", "g_rot_king",
                        300, 450, 1, 40, 3, 1, 2, 9, 1, 37.5, 60, "might:2", "rot_crown", "fox", "fortune", 1,
                        "sword=12", "might=3", "sword=2", "sword=1")),
                List.of(new MetricStore.GauntletFloorRow("run-1", 10, 50000, 10, "The Rot", "", true, false, 2, 1, 7, 0, false,
                        42.5, true, 0, 12.0, true)),
                List.of(new MetricStore.Presence(uuid, 500, "gauntlet_run", "aurora_gauntlet", null, false),
                        new MetricStore.Presence(uuid, 501, "main", "aurora_overworld", "cobble", true))));
        store.close();

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + new File(dir, "metrics.db").getAbsolutePath());
             Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT * FROM gauntlet_runs")) {
                assertTrue(rs.next());
                assertEquals("died", rs.getString("end_reason"));
                assertEquals("g_rot_king", rs.getString("killer"));
                assertEquals(450, rs.getInt("banked"));
                assertEquals(37.5, rs.getDouble("damage_taken"), 1e-9);
                assertEquals("fox", rs.getString("pet"));
            }
            try (ResultSet rs = st.executeQuery("SELECT * FROM gauntlet_floors")) {
                assertTrue(rs.next());
                assertEquals(1, rs.getInt("boss"));
                assertEquals(42.5, rs.getDouble("seconds"), 1e-9);
                assertEquals("The Rot", rs.getString("theme"));
            }
            try (ResultSet rs = st.executeQuery("SELECT mode, afk FROM metric_presence ORDER BY minute")) {
                assertTrue(rs.next());
                assertEquals("gauntlet_run", rs.getString("mode"));
                assertEquals(0, rs.getInt("afk"));
                assertTrue(rs.next());
                assertEquals(1, rs.getInt("afk"));
            }
            try (ResultSet rs = st.executeQuery("PRAGMA table_info(metric_minutes)")) {
                boolean essence = false;
                while (rs.next()) essence |= rs.getString("name").equals("essence");
                assertTrue(essence);
            }
        }
    }

    @Test
    void playersKeepTheirNameJoinsAndFirstSeen() throws Exception {
        UUID uuid = UUID.randomUUID();
        MetricStore store = new MetricStore(dir, Logger.getLogger("MetricStoreTest"));
        store.open();
        store.writeAsync(new MetricStore.Batch(List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new MetricStore.PlayerSeen(uuid, "OldName", 1000, true, false, "vanilla"),
                        new MetricStore.PlayerSeen(uuid, "OldName", 5000, false, false, null))));
        store.writeAsync(new MetricStore.Batch(List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new MetricStore.PlayerSeen(uuid, "NewName", 9000, true, false, null))));
        store.close();

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + new File(dir, "metrics.db").getAbsolutePath());
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM metric_players")) {
            assertTrue(rs.next());
            assertEquals("NewName", rs.getString("name"));
            assertEquals(1000, rs.getLong("first_seen"));
            assertEquals(9000, rs.getLong("last_seen"));
            assertEquals(2, rs.getInt("joins"));
            assertEquals("vanilla", rs.getString("brand"));
            assertFalse(rs.next());
        }
    }

    @Test
    void essenceServerMinesAndNearAreWritten() throws Exception {
        UUID uuid = UUID.randomUUID(), other = UUID.randomUUID();
        MetricStore store = new MetricStore(dir, Logger.getLogger("MetricStoreTest"));
        store.open();
        for (int i = 0; i < 2; i++) {
            store.writeAsync(new MetricStore.Batch(List.of(), List.of(), List.of(), List.of(),
                    List.of(new MetricStore.Presence(uuid, 700 + i, "main", "aurora_overworld", "cobble", false, 1, other.toString())),
                    List.of(),
                    List.of(new MetricStore.EssenceFlow(uuid, 700, "perk", 0, 300), new MetricStore.EssenceFlow(uuid, 700, "level_up", 50, 0)),
                    List.of(new MetricStore.ServerMinute(700 + i, 19.8, 14.2, 2, 900, 350, 1500, 4096)),
                    List.of(new MetricStore.MineReset(1000 + i, "coal", "threshold", 450, 500, 120.5, 0.4, 1))));
        }
        store.close();

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + new File(dir, "metrics.db").getAbsolutePath());
             Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT gained, spent FROM metric_essence WHERE source = 'perk'")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getLong("gained"));
                assertEquals(600, rs.getLong("spent"));
            }
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*), MIN(tps) FROM metric_server")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
                assertEquals(19.8, rs.getDouble(2), 1e-9);
            }
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*), SUM(broken) FROM metric_mines WHERE mine = 'coal'")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
                assertEquals(900, rs.getInt(2));
            }
            try (ResultSet rs = st.executeQuery("SELECT near, near_ids FROM metric_presence LIMIT 1")) {
                assertTrue(rs.next());
                assertEquals(1, rs.getInt("near"));
                assertEquals(other.toString(), rs.getString("near_ids"));
            }
        }
    }

    @Test
    void detailsAreKeyValuePairs() {
        assertEquals("tool=pick level=3 name=Rot_King", org.charky.aurora.features.metrics.Metrics.kv("tool", "pick", "level", 3, "name", "Rot King"));
    }
}
