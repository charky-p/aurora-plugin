package org.charky.aurora.features.player;

import org.charky.aurora.common.util.TextUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.charky.aurora.features.rank.Ranks;

import java.util.function.Function;

// The tab list: a header with who is online, and each player under their rank
public class TabManager {
    private final PlayerManager players;
    // The name as the player chose to colour it, plain white until cosmetics load
    private Function<Player, Component> names = player -> Component.text(player.getName(), NamedTextColor.WHITE);

    // The rank, or ranks, before the name. MEMBER until ranks load
    private Function<Player, Component> ranks = player -> Ranks.MEMBER.component();

    public void setNames(Function<Player, Component> names) {
        this.names = names;
    }

    public void setRanks(Function<Player, Component> ranks) {
        this.ranks = ranks;
    }

    public TabManager(PlayerManager players) {
        this.players = players;
    }

    public void updateAll() {
        String headerStr = "<gradient:#7F7FD5:#91EAE4><bold>AURORAMINES</bold></gradient>\n" +
                            "<yellow>☀ ᴏɴʟɪɴᴇ: " + toSmallCaps(String.valueOf(Bukkit.getOnlinePlayers().size()));

        String footerStr = "<white>ɪᴘ: <aqua>ᴀᴜʀᴀᴍɪɴᴇs100.ᴍɪɴᴇꜰᴏʀᴛ.ᴄᴏᴍ</white>";

        Component header = TextUtils.parse(headerStr);
        Component footer = TextUtils.parse(footerStr);

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendPlayerListHeaderAndFooter(header, footer);

            player.playerListName(ranks.apply(player).append(Component.space()).append(names.apply(player))
                    .append(TextUtils.parse(" " + ping(player.getPing()))));
        }
    }

    // "42ms" after the name: green under 100, yellow under 200, red above
    static String ping(int ms) {
        String colour = ms < 100 ? "<green>" : ms < 200 ? "<yellow>" : "<red>";
        return colour + ms + "ᴍꜱ";
    }

    private String toSmallCaps(String input) {
        return input.replace('0', '₀')
                    .replace('1', '₁')
                    .replace('2', '₂')
                    .replace('3', '₃')
                    .replace('4', '₄')
                    .replace('5', '₅')
                    .replace('6', '₆')
                    .replace('7', '₇')
                    .replace('8', '₈')
                    .replace('9', '₉');
    }
}
