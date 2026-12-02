package org.charky.aurora.features.system;

import org.bukkit.entity.Player;
import org.charky.aurora.common.util.TextUtils;

import java.util.List;

// How to Play in the Aurora menu: the game in a few lines of chat, then every
// command a player has. Staff commands are not listed
public final class HowToPlay {
    private static final List<String> LINES = List.of(
            "",
            "<gradient:#7F7FD5:#91EAE4><b>HOW TO PLAY</b></gradient>",
            "<yellow>1. <white>Mine. <gray>Break blocks in a mine: drops go to your backpack, and every block pays XP and Coins.",
            "<yellow>2. <white>Upgrade. <gray>Click a zone's traders and spend what you mined: each upgrade adds Efficiency and Fortune, or Damage and Looting.",
            "<yellow>3. <white>Fight. <gray>Some upgrades also cost what mobs drop. Each zone has its own.",
            "<yellow>4. <white>Move on. <gray>Max a zone and the next one waits. Levels open new regions.",
            "<yellow>5. <white>Pets. <gray>Pets drop while you mine and ride your Aurora Wisp, adding Fortune and boosts. Feed them Coins.",
            "<yellow>6. <white>Prestige. <gray>At level 300 (the end of the Overworld), start again for prestige tokens, upgrades and free milestones kept for good. The 5th prestige opens the Duneworld.",
            "",
            "<gradient:#7F7FD5:#91EAE4><b>COMMANDS</b></gradient>",
            "<white>/a <dark_gray>- <gray>this menu: profile, wisp, prestige, quests, boosters and more",
            "<white>/quests <dark_gray>- <gray>five daily quests and the Reward Cart",
            "<white>/backpack<gray>, <white>/bp <dark_gray>- <gray>everything you have mined and looted",
            "<white>/customise <dark_gray>- <gray>suffixes, colours, trails, trims and more",
            "<white>/ranks <dark_gray>- <gray>the rank shown by your name",
            "<white>/collections <dark_gray>- <gray>what you have gathered and what the next tier pays",
            "<white>/leaderboard <dark_gray>- <gray>the ten highest levels",
            "<white>/spawn <dark_gray>- <gray>back to this world's spawn",
            "<gray>In chat, <white>[item]<gray> shows what you hold and <white>[inv]<gray> shares your inventory.",
            "");

    private HowToPlay() {
    }

    public static void send(Player player) {
        player.closeInventory();
        for (String line : LINES) player.sendMessage(TextUtils.parse(line));
    }
}
