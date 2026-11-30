package org.charky.aurora.features.player;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.object.ObjectContents;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.rank.Ranks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

// Draws each player's sidebar from their profile in PlayerManager. A game mode can
// show its own lines instead, the Gauntlet does in its world. Under everyone's name
// their health shows in hearts (showHealth)
public class ScoreboardManager {
    // A sidebar never has more lines than this
    private static final int MAX_LINES = 15;

    private static final String HEALTH = "health";
    // What is on right now, and where to join
    private static final String EVENT = "Alpha";
    // An event that is on right now (an Aurora Storm), null for none
    private java.util.function.Supplier<String> event = () -> null;
    private static final String IP = "auramines100.minefort.com";

    private final Map<UUID, Scoreboard> boards = new ConcurrentHashMap<>();
    private final PlayerManager players;
    // Lines to show instead of the profile, null to show the profile
    private Function<Player, List<Component>> override = player -> null;

    public ScoreboardManager(PlayerManager players) {
        this.players = players;
    }

    // Every online player's hearts on every board, "7.5 ❤", a few times a second
    public void showHealth() {
        List<? extends Player> online = List.copyOf(Bukkit.getOnlinePlayers());
        for (Scoreboard board : boards.values()) {
            Objective health = board.getObjective(HEALTH);
            if (health == null) continue;
            for (Player player : online) {
                double hearts = Math.ceil(player.getHealth()) / 2;
                Score score = health.getScore(player.getName());
                score.setScore((int) Math.ceil(player.getHealth()));
                score.numberFormat(NumberFormat.fixed(TextUtils.parse("<white>" + (hearts % 1 == 0 ? String.valueOf((int) hearts) : String.valueOf(hearts)))));
            }
        }
    }

    public void setOverride(Function<Player, List<Component>> override) {
        this.override = override;
    }

    public void setupBoard(Player player) {
        Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = board.registerNewObjective("aurora", Criteria.DUMMY, outlined(TextUtils.getServer()));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        // No red score numbers down the right, only the lines
        obj.numberFormat(NumberFormat.blank());
        Objective health = board.registerNewObjective(HEALTH, Criteria.DUMMY, TextUtils.parse("<red>❤"));
        health.setDisplaySlot(DisplaySlot.BELOW_NAME);

        renderLines(board, obj, lines(player));

        player.setScoreboard(board);
        boards.put(player.getUniqueId(), board);
    }

    public void updateBoard(Player player) {
        Scoreboard board = boards.get(player.getUniqueId());
        if (board == null) return;

        Objective obj = board.getObjective("aurora");
        if (obj == null) return;

        renderLines(board, obj, lines(player));
    }

    public void removeBoard(Player player) {
        boards.remove(player.getUniqueId());
    }

    // One team per line, its prefix is the text, so lines update without flicker. Lines
    // past the end, left from a longer sidebar, are taken off
    private void renderLines(Scoreboard board, Objective obj, List<Component> lines) {
        for (int i = lines.size(); i < MAX_LINES; i++) board.resetScores("§" + Integer.toHexString(i) + "§r");
        for (int i = 0; i < lines.size(); i++) {
            // Unique identifier, color codes have no display
            String entryId = "§" + Integer.toHexString(i) + "§r";

            Team team = board.getTeam("line_" + i);
            if (team == null) team = board.registerNewTeam("line_" + i);

            if (!team.hasEntry(entryId)) team.addEntry(entryId);

            team.prefix(outlined(lines.get(i)));
            obj.getScore(entryId).setScore(lines.size() - i);
        }
    }

    private List<Component> lines(Player player) {
        List<Component> instead = override.apply(player);
        if (instead != null) {
            List<Component> lines = new ArrayList<>(instead);
            lines.addAll(footer());
            return lines;
        }
        PlayerData data = players.get(player);
        // Profile still loading
        if (data == null) return List.of();

        // Short and clear: who you are with your level, your money with the game's own
        // item pictures (sprites, no resource pack), then the rest, then the IP
        String level = "<#FF8AC2>[" + (data.getPrestige() > 0 ? "<accent>✦" + data.getPrestige() + " " : "")
                + "<#FF8AC2>★" + data.getLevel() + "]";
        List<Component> lines = new ArrayList<>(List.of(
                Component.empty(),
                TextUtils.parse("<accent>" + player.getName() + " " + level),
                Component.empty(),
                SUNFLOWER.append(TextUtils.parse(" <white>Coins: <#FFD84D>" + String.format("%,d", data.getCoins()))),
                ESSENCE.append(TextUtils.parse(" <white>Essence: <gradient:#7F7FD5:#91EAE4>" + String.format("%,d", data.getEssence()))),
                Component.empty(),
                TextUtils.parse("<white>Rank: ").append(Ranks.get(data.getRank()).component()),
                TextUtils.parse("<white>Mined: <aqua>" + String.format("%,d", data.getMined())),
                eventLine()));
        lines.addAll(footer());
        return lines;
    }

    public void setEvent(java.util.function.Supplier<String> event) {
        this.event = event;
    }

    // What is on: a live event in Aurora's colours, otherwise the server's stage
    private Component eventLine() {
        String now = event.get();
        if (now != null) return TextUtils.parse("<white>Event: <gradient:#7F7FD5:#91EAE4><b>⚡ " + now);
        return TextUtils.parse("<white>Event: <#C792EA>" + EVENT);
    }

    // A solid black shadow under every letter, the nearest to an outline without a
    // resource pack (shadow colours came in 1.21.4). Lines that set their own keep it
    private static final ShadowColor OUTLINE = ShadowColor.shadowColor(0, 0, 0, 255);

    private static Component outlined(Component line) {
        return line.shadowColor() == null ? line.shadowColor(OUTLINE) : line;
    }

    // The last lines of every sidebar: a gap and the IP
    private static List<Component> footer() {
        return List.of(
                Component.empty(),
                TextUtils.parse("<#7FC8F8>" + IP));
    }

    // A texture of the game's own, drawn in the text: the sunflower for Coins, an
    // amethyst cluster for Essence. Block textures, which every client has
    private static Component sprite(String texture) {
        return Component.object(ObjectContents.sprite(Key.key("minecraft:blocks"), Key.key(texture)));
    }

    private static final Component SUNFLOWER = sprite("minecraft:block/sunflower_front");
    private static final Component ESSENCE = sprite("minecraft:block/amethyst_cluster");
}
