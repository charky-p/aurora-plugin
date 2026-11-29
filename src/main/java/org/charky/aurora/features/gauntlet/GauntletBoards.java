package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.Aurora;
import org.charky.aurora.features.board.BoardManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

// The Gauntlet's floating leaderboards: the top floors, PvP kills, duel ratings, the
// fastest solo runs to sprint_floor, the day's best runs, the week's two boards and the
// highest prestige. Placed and kept up to date by the shared BoardManager (/aurora board)
final class GauntletBoards {
    static final List<String> KINDS = List.of("floors", "pvp", "duels", "week", "sprint", "tower", "prestige", "hill");
    private static final Map<String, String> DESCRIPTIONS = Map.of(
            "floors", "Gauntlet: top floors", "pvp", "Gauntlet: PvP kills", "duels", "Gauntlet: duel rating",
            "week", "Gauntlet: this week's best floor and PvP wins", "sprint", "Gauntlet: fastest solo runs to floor 10",
            "tower", "Gauntlet: today's best runs", "prestige", "Gauntlet: highest prestige",
            "hill", "Gauntlet: King of the Hill wins");
    private static final int ROWS = 10;
    private static final String TITLE = "<gradient:#FF416C:#FF4B2B><b>%s</b></gradient>";

    private final GauntletManager manager;

    GauntletBoards(Aurora plugin, GauntletManager manager) {
        this.manager = manager;
    }

    // Each kind on the shared floating boards (/aurora board), named as it always was
    void register(BoardManager boards) {
        for (String kind : KINDS) boards.register(kind, DESCRIPTIONS.get(kind), then -> then.accept(text(kind)));
    }

    private Component text(String kind) {
        List<String> lines = new ArrayList<>();
        switch (kind) {
            case "floors" -> {
                lines.add(TITLE.formatted("TOP FLOORS"));
                lines.addAll(rows(manager.top(ROWS), profile -> "floor " + profile.best, "Nobody has cleared a floor yet"));
            }
            case "pvp" -> {
                lines.add(TITLE.formatted("PVP KILLS"));
                lines.addAll(rows(manager.topBy(GauntletPvp.KILLS, ROWS), profile -> profile.stat(GauntletPvp.KILLS) + " kills",
                        "Nobody has a PvP kill yet"));
            }
            case "tower" -> {
                lines.add(TITLE.formatted("BEST TODAY"));
                lines.addAll(rows(manager.daily().top(GauntletDaily.today(), ROWS), profile -> "floor " + profile.stat(GauntletDaily.BEST),
                        "No floor cleared today yet"));
            }
            case "sprint" -> {
                lines.add(TITLE.formatted("FASTEST TO FLOOR " + GauntletRuns.sprintFloor(manager.data())));
                lines.addAll(rows(manager.lowestBy(GauntletRuns.SPRINT, ROWS), profile -> GauntletRuns.clock(profile.stat(GauntletRuns.SPRINT)),
                        "Nobody has made it yet"));
            }
            case "hill" -> {
                lines.add(TITLE.formatted("KING OF THE HILL"));
                lines.addAll(rows(manager.topBy(GauntletPvpHill.WINS, ROWS).stream()
                                .filter(entry -> entry.getValue().stat(GauntletPvpHill.WINS) > 0).toList(),
                        profile -> profile.stat(GauntletPvpHill.WINS) + " wins", "Nobody has won the hill yet"));
            }
            case "prestige" -> {
                lines.add(TITLE.formatted("PRESTIGE"));
                lines.addAll(rows(manager.topBy(GauntletPrestige.STAT, ROWS).stream()
                                .filter(entry -> entry.getValue().stat(GauntletPrestige.STAT) > 0).toList(),
                        profile -> "prestige " + profile.stat(GauntletPrestige.STAT), "Nobody has prestiged yet"));
            }
            case "duels" -> {
                lines.add(TITLE.formatted("DUEL RATING"));
                lines.addAll(rows(manager.topBy(GauntletDuels.RATING, ROWS), profile -> String.valueOf(profile.stat(GauntletDuels.RATING)),
                        "Nobody has fought a duel yet"));
            }
            default -> {
                GauntletWeekly weekly = manager.weekly();
                lines.add(TITLE.formatted("THIS WEEK"));
                lines.add("<gray>Paid out in <white>" + GauntletWeekly.timeLeft());
                lines.add("<yellow>Best floor");
                lines.addAll(rows(weekly.top(GauntletWeekly.FLOOR, 3), profile -> "floor " + profile.stat(GauntletWeekly.FLOOR),
                        "Nobody yet this week"));
                lines.add("<yellow>PvP wins");
                lines.addAll(rows(weekly.top(GauntletWeekly.PVP, 3), profile -> profile.stat(GauntletWeekly.PVP) + " wins",
                        "Nobody yet this week"));
            }
        }
        return TextUtils.parse(String.join("<newline>", lines));
    }

    // A board's rows, "1. name - value" with gold, silver and bronze for the top three,
    // or what to say while nobody is on it. The menu's boards too
    static List<String> rows(List<Map.Entry<UUID, GauntletProfile>> top, Function<GauntletProfile, String> value, String empty) {
        List<String> rows = new ArrayList<>();
        int place = 1;
        for (Map.Entry<UUID, GauntletProfile> entry : top) {
            String colour = switch (place) {
                case 1 -> "<gold>";
                case 2 -> "<#C0C0C0>";
                case 3 -> "<#CD7F32>";
                default -> "<gray>";
            };
            rows.add(colour + place++ + ". " + GauntletPrestige.stars(entry.getValue()) + "<white>" + GauntletManager.nameOf(entry.getKey())
                    + " <dark_gray>- " + colour
                    + value.apply(entry.getValue()));
        }
        if (rows.isEmpty()) rows.add("<gray>" + empty);
        return rows;
    }
}
