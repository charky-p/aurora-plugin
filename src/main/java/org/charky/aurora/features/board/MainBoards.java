package org.charky.aurora.features.board;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.player.LeaderboardStat;
import org.charky.aurora.features.player.PlayerManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// The main game's floating boards, one for each /leaderboard stat: level, mined,
// kills, essence and playtime, the top ten as /leaderboard ranks them
public final class MainBoards {
    private static final int ROWS = 10;
    private static final String TITLE = "<gradient:#00C6FF:#0072FF><b>%s</b></gradient>";
    // Nobody: the top alone is wanted, not where some player stands
    private static final UUID NOBODY = new UUID(0, 0);

    private MainBoards() {
    }

    public static void register(BoardManager boards, PlayerManager players) {
        for (LeaderboardStat stat : LeaderboardStat.values()) {
            boards.register(stat.name().toLowerCase(), "Top " + stat.title().toLowerCase(), then ->
                    players.top(stat, ROWS, NOBODY, (top, place) -> {
                        List<String> lines = new ArrayList<>();
                        lines.add(TITLE.formatted("TOP " + stat.title().toUpperCase()));
                        int rank = 1;
                        for (PlayerManager.Entry entry : top) {
                            String colour = colour(rank);
                            lines.add(colour + rank++ + ". <white>" + name(entry.uuid()) + " <dark_gray>- " + colour + stat.format(entry.value()));
                        }
                        if (top.isEmpty()) lines.add("<gray>Nobody yet");
                        then.accept(TextUtils.parse(String.join("<newline>", lines)));
                    }));
        }
    }

    // Gold, silver and bronze for the top three
    static String colour(int place) {
        return switch (place) {
            case 1 -> "<gold>";
            case 2 -> "<#C0C0C0>";
            case 3 -> "<#CD7F32>";
            default -> "<gray>";
        };
    }

    private static String name(UUID uuid) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(uuid);
        return player.getName() == null ? "?" : player.getName();
    }
}
