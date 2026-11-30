package org.charky.aurora.features.chat;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.models.ChatGameModel;
import org.charky.aurora.features.perk.PerkManager;
import org.charky.aurora.features.player.PlayerManager;
import org.charky.aurora.features.system.SettingsMenu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

// Every few minutes a game in chat, under Aurora's name, and the first right answer wins
// 2.50 Coins and 5 Essence: solve the
// sum, unscramble the word, type the word first, or name the country of the flag
// (drawn in coloured blocks). Words and flags come from chat_games.csv. Answers are
// checked as they are typed and the winning one is not shown, so nobody can copy it.
// Players can turn the games off in /a -> Settings; anyone may still answer
public class ChatGames implements Listener {
    static final long EVERY_TICKS = 5 * 60 * 20L;
    static final long ANSWER_TICKS = 60 * 20L;
    // The prize: Coins and a little Essence
    static final double COINS = 2.5;
    static final int ESSENCE = 5;

    private static final String PREFIX = Style.BRAND + " <dark_gray>» <gray>";
    private static final String BLOCK = "█";

    private record Game(List<String> answers, String reveal, long startedMs) {
    }

    private final Plugin plugin;
    private final DataRegistry registry;
    private final PlayerManager players;
    private final PerkManager perks;
    // Set and cleared on the main thread, claimed from chat threads
    private volatile Game current;
    private BukkitTask timeout;

    public ChatGames(Plugin plugin, DataRegistry registry, PlayerManager players, PerkManager perks) {
        this.plugin = plugin;
        this.registry = registry;
        this.players = players;
        this.perks = perks;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::next, EVERY_TICKS, EVERY_TICKS);
    }

    private void next() {
        if (current != null || listeners().isEmpty()) return;
        List<ChatGameModel> words = registry.getChatGames().stream().filter(g -> "word".equals(g.kind)).toList();
        List<ChatGameModel> flags = registry.getChatGames().stream().filter(g -> "flag".equals(g.kind)).toList();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        List<String> lines = new ArrayList<>();
        Game game;
        switch (random.nextInt(4)) {
            case 0 -> {
                Sum sum = Sum.random(random);
                lines.add("First to solve <white><b>" + sum.text() + "</b> <gray>wins!");
                game = new Game(List.of(String.valueOf(sum.value())), String.valueOf(sum.value()), System.currentTimeMillis());
            }
            case 1 -> {
                if (words.isEmpty()) return;
                String word = words.get(random.nextInt(words.size())).answer;
                lines.add("First to unscramble <white><b>" + scramble(word, random) + "</b> <gray>wins!");
                game = new Game(List.of(word), word, System.currentTimeMillis());
            }
            case 2 -> {
                if (words.isEmpty()) return;
                String word = words.get(random.nextInt(words.size())).answer;
                lines.add("First to type <white><b>" + word + "</b> <gray>wins!");
                game = new Game(List.of(word), word, System.currentTimeMillis());
            }
            default -> {
                if (flags.isEmpty()) return;
                ChatGameModel flag = flags.get(random.nextInt(flags.size()));
                lines.add("First to name this country wins!");
                lines.addAll(flagLines(flag.stripes));
                List<String> answers = Arrays.stream(flag.answer.split("/")).map(ChatGames::normalise).toList();
                game = new Game(answers, capitalise(flag.answer.split("/")[0]), System.currentTimeMillis());
            }
        }
        current = game;
        for (Player player : listeners()) {
            TextUtils.display(player, PREFIX + lines.getFirst());
            for (String line : lines.subList(1, lines.size())) TextUtils.display(player, line);
            player.sendMessage(TextUtils.parse("<dark_gray>Prize: ").append(prize()));
            Sounds.CLICK.play(player);
        }
        timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (current != game) return;
            current = null;
            for (Player player : listeners()) {
                TextUtils.display(player, PREFIX + "Nobody got it in time, the answer was <white>" + game.reveal());
            }
        }, ANSWER_TICKS);
    }

    // Before the filter and the renderers, so a right answer never shows in chat
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Game game = current;
        if (game == null) return;
        String typed = normalise(PlainTextComponentSerializer.plainText().serialize(event.message()));
        if (!game.answers().contains(typed)) return;
        synchronized (this) {
            if (current != game) return;
            current = null;
        }
        event.setCancelled(true);
        Player winner = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> win(winner, game));
    }

    private void win(Player winner, Game game) {
        if (timeout != null) timeout.cancel();
        double seconds = (System.currentTimeMillis() - game.startedMs()) / 1000.0;
        players.addCoins(winner, COINS);
        players.addEssence(winner, ESSENCE);
        for (Player player : listeners()) {
            player.sendMessage(TextUtils.parse(PREFIX + "<accent><b>" + winner.getName() + "</b> <gray>got it in <white>"
                    + String.format("%.1f", seconds) + "s<gray>: <white>" + game.reveal() + " ").append(prize()));
        }
        if (!listeners().contains(winner)) winner.sendMessage(TextUtils.parse(PREFIX + "You got it! ").append(prize()));
        Sounds.RARE.play(winner);
    }

    // "+250 [sunflower] +5 [amethyst]", with the game's own pictures
    private static net.kyori.adventure.text.Component prize() {
        return TextUtils.parse("<#FFD84D>+" + Style.coins(COINS) + " ").append(Style.COINS)
                .append(TextUtils.parse(" <gradient:#7F7FD5:#91EAE4>+" + ESSENCE + " ")).append(Style.ESSENCE);
    }

    // Everyone online who has the games on
    private List<Player> listeners() {
        List<Player> on = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (SettingsMenu.Setting.GAMES.isOn(perks, player)) on.add(player);
        }
        return on;
    }

    // "h|#000000|#DD0000|#FFCE00": stripes across (h) or down (v), as lines of blocks
    static List<String> flagLines(String stripes) {
        String[] parts = stripes.split("\\|");
        List<String> colours = List.of(parts).subList(1, parts.length);
        List<String> lines = new ArrayList<>();
        if (parts[0].equals("h")) {
            for (String colour : colours) lines.add("<" + colour + ">" + BLOCK.repeat(9));
        } else {
            StringBuilder line = new StringBuilder();
            int each = Math.max(1, 9 / colours.size());
            for (String colour : colours) line.append("<").append(colour).append(">").append(BLOCK.repeat(each));
            for (int i = 0; i < 3; i++) lines.add(line.toString());
        }
        return lines;
    }

    // The letters in another order, never the word itself
    static String scramble(String word, ThreadLocalRandom random) {
        List<Character> letters = new ArrayList<>();
        for (char c : word.toCharArray()) letters.add(c);
        String out = word;
        for (int tries = 0; tries < 10 && out.equals(word); tries++) {
            Collections.shuffle(letters, random);
            StringBuilder built = new StringBuilder();
            letters.forEach(built::append);
            out = built.toString();
        }
        return out;
    }

    static String normalise(String text) {
        return text.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String capitalise(String text) {
        StringBuilder out = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }

    // a + b × c and the like, worked out the usual way: × before + and -
    record Sum(String text, int value) {
        static Sum random(ThreadLocalRandom random) {
            int a = random.nextInt(2, 21), b = random.nextInt(2, 10), c = random.nextInt(2, 21);
            return switch (random.nextInt(4)) {
                case 0 -> new Sum(a + " + " + b + " × " + c, a + b * c);
                case 1 -> new Sum(a + " × " + b + " - " + c, a * b - c);
                case 2 -> new Sum(a + " + " + c + " - " + b, a + c - b);
                default -> new Sum(a + " × " + b + " + " + c, a * b + c);
            };
        }
    }
}
