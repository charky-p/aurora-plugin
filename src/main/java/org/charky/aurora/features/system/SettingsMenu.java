package org.charky.aurora.features.system;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Sounds;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.features.perk.PerkManager;

import java.util.ArrayList;
import java.util.List;

// /a -> Settings: each one a switch, green when on. Saved with the player's counts
// (PerkManager.raw) under a key that is 1 when the setting is off, so everything
// starts on for a new player
public class SettingsMenu extends PagedMenu {
    public enum Setting {
        TIPS("tips_off", "Tips", Material.BOOK, "A tip in chat every few minutes."),
        PINGS("pings_off", "Chat pings", Material.BELL, "A sound and a line on your action bar|when someone writes @" + "your name."),
        GAMES("chat_games_off", "Chat games", Material.FIREWORK_ROCKET, "A game in chat every few minutes:|first right answer wins Coins and Essence.");

        private final String key;
        private final String name;
        private final Material icon;
        private final String description;

        Setting(String key, String name, Material icon, String description) {
            this.key = key;
            this.name = name;
            this.icon = icon;
            this.description = description;
        }

        public boolean isOn(PerkManager perks, Player player) {
            return perks.raw(player.getUniqueId(), key) <= 0;
        }

        public void set(PerkManager perks, Player player, boolean on) {
            perks.setRaw(player.getUniqueId(), key, on ? 0 : 1);
        }
    }

    private final PerkManager perks;

    public SettingsMenu(DataRegistry registry, PerkManager perks) {
        super(registry, "<gray><b>Settings");
        this.perks = perks;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        List<ItemStack> entries = new ArrayList<>();
        for (Setting setting : Setting.values()) {
            boolean on = setting.isOn(perks, player);
            List<String> lore = new ArrayList<>();
            for (String line : setting.description.split("\\|")) lore.add("<gray>" + line);
            lore.add("");
            lore.add(on ? "<good><b>ON" : "<bad><b>OFF");
            lore.add("");
            lore.add(Style.action(on ? "to turn off" : "to turn on"));
            entries.add(button(on ? setting.icon : Material.GRAY_DYE, (on ? "<good>" : "<gray>") + "<b>" + setting.name, lore, on));
        }
        return entries;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return lore(List.of("<gray>Click a setting to switch it."));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index < 0 || index >= Setting.values().length) return;
        Setting setting = Setting.values()[index];
        setting.set(perks, player, !setting.isOn(perks, player));
        Sounds.CLICK.play(player);
        render(player);
    }
}
