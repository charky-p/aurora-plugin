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
        store.writeAsync(List.of(new MetricStore.Minute(uuid, 100, "cobble", 40, 30, 0, 0, 2, "cobblestone:30", 3, "overworld", "pick.fortune=1")),
                List.of(new MetricStore.Event(1000, uuid, "upgrade", "cobble", "pick.fortune=1 cost=cobblestone:5")));
        store.writeAsync(List.of(new MetricStore.Minute(uuid, 100, "cobble", 40, 10, 1, 1, 0, "cobblestone:12", 4, "overworld", "pick.fortune=2")),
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
}
