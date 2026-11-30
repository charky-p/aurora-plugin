package org.charky.aurora.features.player;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.perk.PerkManager;
import org.charky.aurora.features.system.SettingsMenu;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// "@Name" in chat pings that player: their name lights up in the message for
// everyone, and they hear a ping and see who called them on the action bar.
// Only players online count, any case, and nobody pings themselves
public class ChatPings implements Listener {
    private static final Pattern MENTION = Pattern.compile("@(\\w{3,16})");

    private final Plugin plugin;
    private final PerkManager perks;

    public ChatPings(Plugin plugin, PerkManager perks) {
        this.plugin = plugin;
        this.perks = perks;
    }

    // LOW like the item showcase, so the rank renderer still wraps the changed message
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player sender = event.getPlayer();
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message());

        Set<Player> pinged = new LinkedHashSet<>();
        Matcher matcher = MENTION.matcher(plain);
        while (matcher.find()) {
            Player target = Bukkit.getPlayerExact(matcher.group(1));
            if (target == null) {
                // getPlayerExact is case sensitive on some servers, look the slow way
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online.getName().equalsIgnoreCase(matcher.group(1))) target = online;
                }
            }
            if (target != null && !target.equals(sender)) pinged.add(target);
        }
        if (pinged.isEmpty()) return;

        Component message = event.message();
        for (Player target : pinged) {
            message = message.replaceText(TextReplacementConfig.builder()
                    .match("(?i)@" + Pattern.quote(target.getName()) + "\\b")
                    .replacement(TextUtils.parse("<accent><b>@" + target.getName() + "</b></accent>"))
                    .build());
        }
        event.message(message);

        // Sounds and the action bar from the main thread
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player target : pinged) {
                // Highlighted either way, the sound only for those who keep pings on
                if (!target.isOnline() || !SettingsMenu.Setting.PINGS.isOn(perks, target)) continue;
                target.playSound(target, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.6f);
                target.sendActionBar(TextUtils.parse("<accent><b>" + sender.getName() + "</b> <gray>mentioned you in chat"));
            }
        });
    }
}
