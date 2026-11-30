package org.charky.aurora.common.style;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

// One sound for each kind of moment, so the same thing always sounds the same
public enum Sounds {
    // A button that does something small, a tab, a toggle
    CLICK(Sound.UI_BUTTON_CLICK, 0.4f, 1.2f),
    // A menu opens or turns a page
    PAGE(Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.1f),
    // Something bought or claimed
    BUY(Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f),
    // Can't: too poor, locked, not allowed
    DENY(Sound.ENTITY_VILLAGER_NO, 0.6f, 1f),
    // Something done that the player asked for: saved, set, toggled on
    SUCCESS(Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 2f),
    LEVEL_UP(Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1f),
    // A rare drop, a milestone, an unlock
    RARE(Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);

    private final Sound sound;
    private final float volume;
    private final float pitch;

    Sounds(Sound sound, float volume, float pitch) {
        this.sound = sound;
        this.volume = volume;
        this.pitch = pitch;
    }

    // Only the player hears it. Safe from chat threads too: it is played on the main thread
    public void play(Player player) {
        if (Bukkit.isPrimaryThread()) player.playSound(player, sound, volume, pitch);
        else Bukkit.getScheduler().runTask(JavaPlugin.getProvidingPlugin(Sounds.class), () -> play(player));
    }
}
