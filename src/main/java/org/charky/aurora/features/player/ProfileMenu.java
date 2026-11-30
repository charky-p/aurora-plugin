package org.charky.aurora.features.player;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.style.Style;
import org.charky.aurora.common.util.ItemStats;
import org.charky.aurora.core.DataRegistry;
import org.charky.aurora.core.data.StatData;
import org.charky.aurora.features.rank.Ranks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

// /a -> Profile: who you are (level, Coins, Essence...) on your head at the top, and
// every stat you have, each with its total and where it comes from. What you wear
// (armour, the off hand) always counts; of the tools and weapons you carry, the best
// one for the stat counts, since you hold one at a time. Stats with the same name
// (Damage from a sword's Sharpness and a bow's Power) are one entry
public class ProfileMenu extends PagedMenu {
    private static final int HEAD_SLOT = 4;

    private final PlayerManager players;
    // What the wisp's pets add to a stat, 0 for one they never give
    private final BiFunction<Player, String, Double> pets;

    // One line of where a stat comes from
    private record Source(String item, double value) {
    }

    private record Total(StatData stat, double value, List<Source> sources) {
    }

    public ProfileMenu(DataRegistry registry, PlayerManager players, BiFunction<Player, String, Double> pets) {
        super(registry, "<accent><b>Profile");
        this.players = players;
        this.pets = pets;
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        List<ItemStack> entries = new ArrayList<>();
        for (Total total : totals(player)) {
            List<String> lore = new ArrayList<>();
            lore.add("<white><b>+" + total.stat().format(total.value()) + "</b> <gray>in all");
            lore.add("");
            lore.add("<gray>From");
            for (Source source : total.sources()) {
                lore.add("<dark_gray>» <gray>" + source.item() + " <white>+" + total.stat().format(source.value()));
            }
            entries.add(button(material(total.stat().icon(), Material.PAPER), "<b>" + total.stat().label(), lore));
        }
        return entries;
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return lore(summary(player));
    }

    @Override
    protected void decorate(Player player, Inventory inventory) {
        inventory.setItem(HEAD_SLOT, head(player, "<accent><b>" + player.getName(), summary(player)));
    }

    // Level and the XP into it, currencies and counts
    private List<String> summary(Player player) {
        PlayerData data = players.get(player);
        if (data == null) return List.of("<gray>Loading...");
        long next = Levels.xpForNext(data.getLevel());
        String rank = PlainTextComponentSerializer.plainText().serialize(Ranks.get(data.getRank()).component());
        return List.of(
                "<gray>Rank <white>" + rank,
                "<gray>Level <white>" + data.getLevel() + " <dark_gray>(" + Style.compact(data.getXp()) + "/" + Style.compact(next) + " XP)",
                "<gray>Prestige <white>" + data.getPrestige(),
                "",
                "<#FFD84D>⛃ <gray>Coins <#FFD84D>" + String.format("%,d", data.getCoins()),
                "<#91EAE4>🔥 <gray>Essence <gradient:#7F7FD5:#91EAE4>" + String.format("%,d", data.getEssence()),
                "",
                "<gray>Blocks mined <white>" + String.format("%,d", data.getMined()),
                "<gray>Kills <white>" + String.format("%,d", data.getKills()),
                "<gray>Played <white>" + playtime(data.getPlaytime()));
    }

    // Every stat the player has above 0, in stats.csv order, one per name
    private List<Total> totals(Player player) {
        Map<String, List<StatData>> byName = new LinkedHashMap<>();
        for (StatData stat : registry.getStats()) byName.computeIfAbsent(stat.name(), k -> new ArrayList<>()).add(stat);

        List<ItemStack> worn = new ArrayList<>(List.of(player.getInventory().getArmorContents()));
        worn.add(player.getInventory().getItemInOffHand());
        ItemStack[] carried = player.getInventory().getStorageContents();

        List<Total> totals = new ArrayList<>();
        for (List<StatData> group : byName.values()) {
            List<Source> sources = new ArrayList<>();
            for (ItemStack item : worn) {
                double value = valueOf(item, group);
                if (value > 0) sources.add(new Source(name(item), value));
            }
            ItemStack best = null;
            double bestValue = 0;
            for (ItemStack item : carried) {
                double value = valueOf(item, group);
                if (value > bestValue) {
                    best = item;
                    bestValue = value;
                }
            }
            if (best != null) sources.add(new Source(name(best), bestValue));
            double fromPets = group.stream().mapToDouble(stat -> pets.apply(player, stat.id())).sum();
            if (fromPets > 0) sources.add(new Source("Wisp pets", fromPets));
            double sum = sources.stream().mapToDouble(Source::value).sum();
            if (sum > 0) totals.add(new Total(group.getFirst(), sum, sources));
        }
        return totals;
    }

    private static double valueOf(ItemStack item, List<StatData> group) {
        double value = 0;
        for (StatData stat : group) value += ItemStats.value(item, stat.id());
        return value;
    }

    private static String name(ItemStack item) {
        return PlainTextComponentSerializer.plainText().serialize(item.effectiveName());
    }

    // "3h 25m", "12m"
    private static String playtime(long seconds) {
        long hours = seconds / 3600, minutes = seconds % 3600 / 60;
        return hours > 0 ? hours + "h " + minutes + "m" : minutes + "m";
    }
}
