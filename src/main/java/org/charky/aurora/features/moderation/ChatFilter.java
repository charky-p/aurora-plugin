package org.charky.aurora.features.moderation;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.charky.aurora.common.util.TextUtils;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Keeps chat readable. Blocks a player who sends too many messages too fast, or the
// same message again; tones down messages that shout (mostly capitals become lower
// case) and long runs of one letter ("noooooo" becomes "nooo"). Staff are left alone.
// Chat runs off the main thread, so the state is per player and kept thread safe
public class ChatFilter implements Listener {
    // At most RATE_COUNT messages in RATE_MS
    static final int RATE_COUNT = 4;
    static final long RATE_MS = 6_000;
    // The same as one of the last REPEAT_MEMORY messages within REPEAT_MS is blocked
    static final int REPEAT_MEMORY = 2;
    static final long REPEAT_MS = 30_000;
    // A message with this many letters or more, more than CAPS_SHARE of them capitals
    static final int CAPS_MIN_LETTERS = 8;
    static final double CAPS_SHARE = 0.6;
    // Runs of one character longer than this are cut to it
    static final int MAX_RUN = 3;

    private record Sent(String text, long at) {
    }

    private final Map<UUID, Deque<Sent>> history = new ConcurrentHashMap<>();

    // After mutes, before the item showcase and pings change the message
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission("aurora.mod") || player.hasPermission("aurora.admin")) return;

        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        long now = System.currentTimeMillis();
        Deque<Sent> sent = history.computeIfAbsent(player.getUniqueId(), k -> new ArrayDeque<>());

        String blocked;
        synchronized (sent) {
            blocked = check(sent, normalise(text), now);
            if (blocked == null) {
                sent.addLast(new Sent(normalise(text), now));
                while (sent.size() > Math.max(RATE_COUNT, REPEAT_MEMORY)) sent.removeFirst();
            }
        }
        if (blocked != null) {
            event.setCancelled(true);
            TextUtils.error(player, blocked);
            return;
        }

        String cleaned = clean(text);
        if (!cleaned.equals(text)) event.message(Component.text(cleaned));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        history.remove(event.getPlayer().getUniqueId());
    }

    // Why the message may not be sent, null when it may
    static String check(Deque<Sent> sent, String text, long now) {
        long recent = sent.stream().filter(s -> now - s.at() < RATE_MS).count();
        if (recent >= RATE_COUNT) return "Slow down, you're sending messages too fast";
        int looked = 0;
        for (var it = sent.descendingIterator(); it.hasNext() && looked < REPEAT_MEMORY; looked++) {
            Sent last = it.next();
            if (now - last.at() < REPEAT_MS && !text.isEmpty() && last.text().equals(text)) {
                return "You just said that";
            }
        }
        return null;
    }

    // What counts as the same message: no case, spaces or symbols
    static String normalise(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    // Shouting in lower case, long runs of a character cut short
    static String clean(String text) {
        long letters = text.chars().filter(Character::isLetter).count();
        long capitals = text.chars().filter(Character::isUpperCase).count();
        String out = letters >= CAPS_MIN_LETTERS && capitals > letters * CAPS_SHARE ? text.toLowerCase(Locale.ROOT) : text;
        return out.replaceAll("(.)\\1{" + MAX_RUN + ",}", "$1".repeat(MAX_RUN));
    }

    // For the tests: a fresh history to check against
    static Deque<Sent> history() {
        return new ArrayDeque<>();
    }

    static void remember(Deque<Sent> sent, String text, long at) {
        sent.addLast(new Sent(normalise(text), at));
    }
}
