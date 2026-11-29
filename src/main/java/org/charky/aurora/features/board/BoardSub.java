package org.charky.aurora.features.board;

import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.features.system.commands.AuroraSubCommand;

import java.util.ArrayList;
import java.util.List;

/**
 * /aurora board: floating leaderboards for the main game and the Gauntlet, placed where
 * you stand, kept up to date every half minute, saved with the world
 */
public class BoardSub implements AuroraSubCommand {
    private static final double LIST_REACH = 32;
    private static final float MIN_SCALE = 0.5f;
    private static final float MAX_SCALE = 5f;

    private final Aurora plugin;

    public BoardSub(Aurora plugin) {
        this.plugin = plugin;
    }

    private BoardManager boards() {
        return plugin.getBoardManager();
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            TextUtils.error(sender, "Boards are placed where you stand, in game");
            return;
        }
        if (args.length == 0) {
            TextUtils.usage(sender, getFullUsage());
            TextUtils.display(sender, "<gray>Kinds: <white>" + String.join(", ", boards().kinds()));
            return;
        }
        switch (args[0].toLowerCase()) {
            case "remove" -> {
                String removed = boards().removeNearest(player);
                if (removed == null) TextUtils.error(player, "No board within 8 blocks");
                else TextUtils.success(player, "Took down the " + removed + " board");
            }
            case "removeall" -> {
                if (args.length < 2 || (!args[1].equalsIgnoreCase("all") && !boards().exists(args[1]))) {
                    TextUtils.usage(player, "/aurora board removeall <kind|all> (in this world)");
                    return;
                }
                int removed = boards().removeAll(player.getWorld(), args[1].toLowerCase());
                TextUtils.success(player, "Took down " + removed + " board" + (removed == 1 ? "" : "s") + " in this world");
            }
            case "list" -> list(player);
            case "refresh" -> {
                boards().refresh();
                TextUtils.success(player, "Every board is being brought up to date");
            }
            default -> place(player, args[0].toLowerCase(), args);
        }
    }

    private void place(Player player, String kind, String[] args) {
        if (!boards().exists(kind)) {
            TextUtils.error(player, "No board called " + kind + ". Kinds: " + String.join(", ", boards().kinds()));
            return;
        }
        float scale = 1;
        if (args.length > 1) {
            try {
                scale = Float.parseFloat(args[1]);
            } catch (NumberFormatException e) {
                TextUtils.error(player, "The scale is a number, 1 for normal size");
                return;
            }
            if (scale < MIN_SCALE || scale > MAX_SCALE) {
                TextUtils.error(player, "The scale goes from " + MIN_SCALE + " to " + MAX_SCALE);
                return;
            }
        }
        boards().place(player, kind, scale);
        TextUtils.success(player, "The " + kind + " board is up and keeps itself up to date. /aurora board remove takes it down");
    }

    private void list(Player player) {
        List<TextDisplay> near = boards().nearby(player, LIST_REACH);
        TextUtils.display(player, "<aqua><b>BOARDS</b> <gray>within " + (int) LIST_REACH + " blocks");
        if (near.isEmpty()) TextUtils.display(player, " <gray>None");
        for (TextDisplay board : near) {
            Location at = board.getLocation();
            TextUtils.display(player, " <dark_gray>» <white>" + boards().kindOf(board) + " <gray>" + at.getBlockX() + " " + at.getBlockY()
                    + " " + at.getBlockZ() + " <dark_gray>(" + Math.round(at.distance(player.getLocation())) + " blocks)");
        }
    }

    @Override
    public List<String> tabComplete(Player player, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(boards().kinds());
            options.addAll(List.of("remove", "removeall", "list", "refresh"));
            return TextUtils.getCompletions(args[0], options);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("removeall")) {
            List<String> options = new ArrayList<>(boards().kinds());
            options.add("all");
            return TextUtils.getCompletions(args[1], options);
        }
        if (args.length == 2 && boards().exists(args[0])) return TextUtils.getCompletions(args[1], List.of("1", "1.5", "2", "3"));
        return List.of();
    }

    @Override
    public String getUsage() {
        return "<kind> [scale] | remove | removeall <kind|all> | list | refresh";
    }

    @Override
    public String getName() {
        return "board";
    }

    @Override
    public String getDescription() {
        return "Floating leaderboards for the main game and the Gauntlet";
    }

    @Override
    public List<String> getInfo() {
        List<String> info = new ArrayList<>();
        info.add("A floating leaderboard where you stand, kept up to date every 30 seconds and saved with the world");
        for (String kind : boards().kinds()) info.add(kind + ": " + boards().description(kind));
        info.add("remove: the nearest board within 8 blocks; removeall <kind|all>: every one in this world; list: boards within 32");
        return info;
    }
}
