package org.charky.aurora.features.gauntlet;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.menu.PagedMenu;
import org.charky.aurora.common.util.TextUtils;
import org.charky.aurora.features.gauntlet.GauntletExtras.Pet;
import org.charky.aurora.features.spawner.MobData;

import java.util.ArrayList;
import java.util.List;

// Pets (pets.csv): the ones owned with their level and bonus, the ones for sale, and
// the boss each of the others drops from. Clicking an owned pet takes it out or puts
// it away, clicking one for sale buys it
public class PetsMenu extends PagedMenu {
    private final GauntletManager manager;
    private final GauntletRuns runs;
    private final List<Pet> pets;

    public PetsMenu(GauntletManager manager, GauntletRuns runs) {
        super(manager.registry(), "Pets");
        this.manager = manager;
        this.runs = runs;
        this.pets = List.copyOf(manager.data().extras().pets().values());
    }

    @Override
    protected List<ItemStack> entries(Player player) {
        GauntletProfile profile = manager.profile(player);
        GauntletPets keeper = runs.pets();
        List<ItemStack> items = new ArrayList<>();
        for (Pet pet : pets) {
            boolean owned = profile.pets.containsKey(pet.id());
            boolean out = pet.id().equals(profile.activePet());
            int level = keeper.level(profile, pet.id());
            Material egg = Material.matchMaterial(pet.entity() + "_SPAWN_EGG");
            ItemStack item = new ItemStack(owned ? (egg == null ? Material.BONE : egg) : Material.GRAY_DYE);
            item.editMeta(meta -> {
                meta.displayName(TextUtils.parse("<!italic>" + (owned ? "<green><b>" + pet.name() + "</b> <gray>Lv " + level
                        : "<white><b>" + pet.name())));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtils.parse("<!italic><gray>" + pet.description()));
                lore.add(TextUtils.parse("<!italic><gray>Now: <white>" + bonus(pet, owned ? level : 1)
                        + " <dark_gray>(max " + bonus(pet, (int) manager.data().setting("pet_max_level", 25)) + ")"));
                if (owned) {
                    int[] progress = keeper.progress(profile, pet.id());
                    lore.add(progress[1] == 0 ? TextUtils.parse("<!italic><gold>Highest level")
                            : TextUtils.parse("<!italic><gray>Next level: <white>" + progress[0] + "/" + progress[1] + " <gray>kills"));
                }
                lore.add(Component.empty());
                if (out) lore.add(TextUtils.parse("<!italic><green>Out with you <yellow>(click to put away)"));
                else if (owned) lore.add(TextUtils.parse("<!italic><yellow>Click to take it out"));
                else if (pet.shards() > 0) {
                    lore.add(TextUtils.parse("<!italic><gray>Price: <aqua>" + pet.shards() + " Shards"));
                    lore.add(TextUtils.parse("<!italic><yellow>Click to buy"));
                } else {
                    MobData boss = manager.registry().getMob(pet.boss());
                    String name = boss == null ? pet.boss() : PlainTextComponentSerializer.plainText().serialize(boss.displayName());
                    lore.add(TextUtils.parse("<!italic><gray>" + fmt(pet.chance()) + "% chance from <white>" + name));
                }
                meta.lore(lore);
                if (out) meta.setEnchantmentGlintOverride(true);
            });
            items.add(item);
        }
        return items;
    }

    // "+4.5% Shards", "1.2 health every 5s"
    private static String bonus(Pet pet, int level) {
        String amount = fmt(Math.round(pet.bonus(level) * 10) / 10.0);
        return switch (pet.stat()) {
            case "shards" -> "+" + amount + "% Shards";
            case "damage" -> "+" + amount + "% damage";
            case "crit" -> "+" + amount + "% crit chance";
            case "petregen" -> amount + " health every 5s";
            case "clearheal" -> amount + " health a floor cleared";
            case "rerollchance" -> amount + "% free reroll chance";
            default -> amount;
        };
    }

    private static String fmt(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    @Override
    protected List<Component> info(Player player, List<ItemStack> entries) {
        return List.of(TextUtils.parse("<!italic><gray>One pet follows you in runs."),
                TextUtils.parse("<!italic><gray>It levels up from your kills."),
                TextUtils.parse("<!italic><gray>Shards: <aqua>" + manager.profile(player).shards));
    }

    @Override
    protected void onEntryClick(Player player, int index) {
        if (index >= pets.size()) return;
        Pet pet = pets.get(index);
        GauntletPets keeper = runs.pets();
        String problem = manager.profile(player).pets.containsKey(pet.id()) ? keeper.choose(player, pet.id()) : keeper.buy(player, pet.id());
        if (problem != null) TextUtils.error(player, problem);
        render(player);
    }

    @Override
    protected void back(Player player) {
        manager.openMenu(player);
    }
}
