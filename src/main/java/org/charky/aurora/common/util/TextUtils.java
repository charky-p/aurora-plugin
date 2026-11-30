package org.charky.aurora.common.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.style.Style;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class TextUtils {
    private static final String SERVER = "<gradient:#7F7FD5:#91EAE4><b>ᴀᴜʀᴏʀᴀᴍɪɴᴇꜱ</b></gradient>";
    // Every message from the game: the name, then gray text with white values
    private static final String PREFIX = Style.BRAND + " <dark_gray>» <gray>";
    // MiniMessage with Aurora's own tags (<sc>, <accent>, <action>…), see Style
    private static final MiniMessage mm = MiniMessage.builder()
            .tags(TagResolver.resolver(StandardTags.defaults(), Style.TAGS))
            .build();

    // Stop instances
    private TextUtils() {}

    public static Component getServer() {
        return parse(SERVER);
    }

    public static Component parse(String message) {
        return mm.deserialize(message);
    }

    // Proper command with prefix
    public static void send(CommandSender sender, String message) {
        sender.sendMessage(parse(PREFIX + message));
    }

    // A message with the prefix, for one that goes on with a component
    public static Component prefixed(String message) {
        return parse(PREFIX + message);
    }

    // Display without prefix
    public static void display(CommandSender sender, String message) {
        sender.sendMessage(parse(message));
    }

    // Usage prefix
    public static void usage(CommandSender sender, String usage) {
        send(sender, "<red>Usage: " + usage);
    }

    // Red, with the "can't" sound for a player
    public static void error(CommandSender sender, String error) {
        send(sender, "<bad>" + error);
        if (sender instanceof Player player) Sounds.DENY.play(player);
    }

    public static void success(CommandSender sender, String success) {
        send(sender, "<good>" + success);
    }

    public static void warn(CommandSender sender, String warning) {
        send(sender, "<action>" + warning);
    }

    public static void line(CommandSender sender, String color) {
        display(sender, color + "<st>                                                                                 </st>");
    }

    // Online players whose name starts with the input, for tab completion
    public static List<String> playerCompletions(String input) {
        return getCompletions(input, Bukkit.getOnlinePlayers().stream().map(Player::getName).toList());
    }

    // Options that start with the input, then those that only contain it, so "scythe"
    // finds ghoul_scythe. For long lists nobody knows the first letters of
    public static List<String> searchCompletions(String input, Collection<String> options) {
        String typed = input.toLowerCase();
        List<String> found = new ArrayList<>(getCompletions(input, options));
        options.stream()
                .filter(name -> !name.toLowerCase().startsWith(typed) && name.toLowerCase().contains(typed))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(found::add);
        return found;
    }

    public static List<String> getCompletions(String input, Collection<String> options) {
        return options
                .stream()
                .filter(name -> name.toLowerCase().startsWith(input.toLowerCase()))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }
}
