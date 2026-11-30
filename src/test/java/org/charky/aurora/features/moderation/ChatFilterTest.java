package org.charky.aurora.features.moderation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatFilterTest {
    @Test
    void tooManyMessagesTooFastAreBlocked() {
        var sent = ChatFilter.history();
        for (int i = 0; i < ChatFilter.RATE_COUNT; i++) ChatFilter.remember(sent, "message " + i, 1_000 + i);
        assertNotNull(ChatFilter.check(sent, "another", 2_000));
        assertNull(ChatFilter.check(sent, "another", 1_000 + ChatFilter.RATE_MS + 10));
    }

    @Test
    void theSameMessageAgainIsBlockedWhateverItsCaseOrSymbols() {
        var sent = ChatFilter.history();
        ChatFilter.remember(sent, "selling coal!", 0);
        assertNotNull(ChatFilter.check(sent, ChatFilter.normalise("SELLING   coal"), 5_000));
        assertNull(ChatFilter.check(sent, ChatFilter.normalise("selling coal"), ChatFilter.REPEAT_MS + 1));
        assertNull(ChatFilter.check(sent, ChatFilter.normalise("buying coal"), 5_000));
    }

    @Test
    void shoutingIsLoweredAndLongRunsCut() {
        assertEquals("anyone want to trade", ChatFilter.clean("ANYONE WANT TO TRADE"));
        assertEquals("OK lol", ChatFilter.clean("OK lol"));
        assertEquals("nooo way!!!", ChatFilter.clean("noooooooo way!!!!!!"));
    }
}
