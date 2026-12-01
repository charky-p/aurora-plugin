package org.charky.aurora.core.database;

import org.charky.aurora.features.quest.CartReward;
import org.charky.aurora.features.quest.Daily;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

// Dailies, milestone counts and the Reward Cart survive a save and load
class DailyQuestStoreTest {
    @TempDir
    File dir;
    private Database db;
    private DailyQuestStore store;
    private final UUID uuid = UUID.randomUUID();

    @BeforeEach
    void setUp() throws Exception {
        db = new Database(new File(dir, "test.db"), Logger.getLogger("DailyQuestStoreTest"));
        Schema.create(db);
        store = new DailyQuestStore(db);
    }

    @AfterEach
    void tearDown() throws Exception {
        db.close();
    }

    @Test
    void dailiesKeepProgressAndARerollReplacesTheSlot() {
        store.saveDaily(uuid, new Daily("slot_1", "2026-12-01", "one_block", "coal_ore", 150, 0, 75, 1));
        store.saveProgress(uuid, "slot_1", 40);
        Daily loaded = store.loadDailies(uuid).get("slot_1");
        assertEquals("coal_ore", loaded.target);
        assertEquals(40, loaded.progress());
        assertEquals(75, loaded.coins);

        store.saveDaily(uuid, new Daily("slot_1", "2026-12-01", "mobs", null, 30, 0, 75, 1));
        Map<String, Daily> after = store.loadDailies(uuid);
        assertEquals(1, after.size());
        assertEquals("mobs", after.get("slot_1").kind);
        assertNull(after.get("slot_1").target);
        assertEquals(0, after.get("slot_1").progress());
    }

    @Test
    void dayAndLifetimeRoundTrip() {
        assertNull(store.loadDay(uuid));
        store.saveDay(uuid, new DailyQuestStore.DayState("2026-12-01", 1, true));
        assertEquals(new DailyQuestStore.DayState("2026-12-01", 1, true), store.loadDay(uuid));

        store.saveLifetime(uuid, "blocks", 12_345, 2);
        long[] blocks = store.loadLifetime(uuid).get("blocks");
        assertArrayEquals(new long[]{12_345, 2}, blocks);
    }

    @Test
    void cartRewardsStayUntilCollected() {
        store.addToCart(uuid, new CartReward("a", 1, "Quick Task: Mine 500 blocks", 75, 1, null, null));
        store.addToCart(uuid, new CartReward("b", 2, "Daily Bonus", 0, 0, "coin_booster", null));
        List<CartReward> cart = store.loadCart(uuid);
        assertEquals(List.of("a", "b"), cart.stream().map(CartReward::id).toList());
        assertEquals("coin_booster", cart.get(1).booster());

        store.removeFromCart("a");
        assertEquals(List.of("b"), store.loadCart(uuid).stream().map(CartReward::id).toList());

        store.removeAll(uuid);
        assertTrue(store.loadCart(uuid).isEmpty());
    }
}
