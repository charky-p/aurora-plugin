package org.charky.aurora.features.gauntlet;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.charky.aurora.features.gauntlet.GauntletRun.Member;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// What a player's boons, held gear's perks, armour set and talents add up to in a run,
// the attributes and effects that carry them, and the draw of boons to pick from
final class GauntletBonuses {
    private static final NamespacedKey HEALTH_BOON = new NamespacedKey("aurora", "gauntlet_health");
    private static final NamespacedKey SPEED_BOON = new NamespacedKey("aurora", "gauntlet_speed");
    private static final NamespacedKey ABSORB_BOON = new NamespacedKey("aurora", "gauntlet_absorb");
    private static final NamespacedKey TALENT_HEALTH = new NamespacedKey("aurora", "gauntlet_talent_health");

    private final GauntletManager manager;

    GauntletBonuses(GauntletManager manager) {
        this.manager = manager;
    }

    private GauntletData data() {
        return manager.data();
    }

    // A boon's stat added up over its stacks
    double boonTotal(Member member, String stat) {
        if (member == null) return 0;
        double total = 0;
        for (Map.Entry<String, Integer> entry : member.boons.entrySet()) {
            GauntletData.Boon boon = data().boons().get(entry.getKey());
            if (boon != null) total += boon.effect(stat) * entry.getValue();
        }
        return total;
    }

    // A perk stat of the gear held (or worn as a set), for the levels the player has
    double perkTotal(Player player, String stat) {
        GauntletProfile profile = manager.profile(player);
        String held = GauntletGear.gearId(player.getInventory().getItemInMainHand());
        double total = 0;
        if (held != null) {
            for (GauntletData.Perk perk : data().perksOf(held)) {
                if (perk.stat().equals(stat) && profile.level(held) >= perk.level()) total += perk.amount();
            }
        }
        return total + setTotal(profile, stat);
    }

    // An armour set stat: every set perk whose level all four pieces have reached
    double setTotal(GauntletProfile profile, String stat) {
        int lowest = armorSetLevel(profile);
        double total = 0;
        for (GauntletData.Perk perk : data().perksOf(GauntletData.ARMOR_SET)) {
            if (perk.stat().equals(stat) && lowest >= perk.level()) total += perk.amount();
        }
        return total;
    }

    // The lowest level of the armour pieces, 0 while one is missing
    int armorSetLevel(GauntletProfile profile) {
        int lowest = Integer.MAX_VALUE;
        boolean any = false;
        for (GauntletData.Gear gear : data().gear().values()) {
            if (!gear.armor()) continue;
            any = true;
            lowest = Math.min(lowest, Math.max(0, profile.level(gear.id())));
        }
        return any ? lowest : 0;
    }

    // How far up the tower a player's gear stands: their best weapon's level or their
    // armour set's, whichever is higher (either one alone makes low floors trivial),
    // times hard_floors_a_level (gear is tuned to about half the floor). At least 1
    int gearFloor(GauntletProfile profile) {
        int weapon = 0;
        for (GauntletData.Gear gear : data().gear().values()) {
            if (!gear.armor() && !gear.kind().equals("shield")) weapon = Math.max(weapon, profile.level(gear.id()));
        }
        int level = Math.max(weapon, armorSetLevel(profile));
        return Math.max(1, (int) Math.round(level * data().setting("hard_floors_a_level", 2)));
    }

    // A talent's stat added up over its levels
    double talentTotal(GauntletProfile profile, String stat) {
        return manager.talentTotal(profile, stat);
    }

    // Talents, pets, relics and prestige, see GauntletManager.extra
    double extra(Player player, String stat) {
        return player == null ? 0 : manager.extra(player, stat);
    }

    // Boons not taken to their max, picked by the weight of their rarity, none twice, of
    // one rarity only when one is given. A legendary that has opened up is always one of
    // a pick of several
    List<String> pickBoons(Member member, int count, String rarity) {
        List<GauntletData.Boon> open = new ArrayList<>();
        for (GauntletData.Boon boon : data().boons().values()) {
            if (member.stacks(boon.id()) < boon.max() && (rarity == null || boon.rarity().equals(rarity))
                    && unlocked(member, boon)) open.add(boon);
        }
        List<String> picked = new ArrayList<>();
        // The Lucky talent adds its points to the weight of rare and epic boons
        double luck = extra(org.bukkit.Bukkit.getPlayer(member.id), "luck");
        List<GauntletData.Boon> legendary = open.stream().filter(GauntletData.Boon::legendary).toList();
        if (count > 1 && !legendary.isEmpty()) {
            GauntletData.Boon chosen = legendary.get(ThreadLocalRandom.current().nextInt(legendary.size()));
            picked.add(chosen.id());
            open.remove(chosen);
        }
        while (picked.size() < count && !open.isEmpty()) {
            double total = 0;
            for (GauntletData.Boon boon : open) total += rarityWeight(boon, luck);
            double roll = ThreadLocalRandom.current().nextDouble(total);
            GauntletData.Boon chosen = open.getLast();
            for (GauntletData.Boon boon : open) {
                roll -= rarityWeight(boon, luck);
                if (roll < 0) {
                    chosen = boon;
                    break;
                }
            }
            picked.add(chosen.id());
            open.remove(chosen);
        }
        return picked;
    }

    // Every boon but a legendary; a legendary once each boon it needs has legendary_stacks
    // stacks, or that boon's max if lower
    boolean unlocked(Member member, GauntletData.Boon boon) {
        return unlocked(member, boon, data().boons(), (int) data().setting("legendary_stacks", 2));
    }

    static boolean unlocked(Member member, GauntletData.Boon boon, Map<String, GauntletData.Boon> boons, int needed) {
        for (String id : boon.requires()) {
            GauntletData.Boon required = boons.get(id);
            if (required == null || member.stacks(id) < Math.min(needed, required.max())) return false;
        }
        return true;
    }

    private double rarityWeight(GauntletData.Boon boon, double luck) {
        double weight = data().setting("rarity_" + boon.rarity(), boon.rarity().equals("common") ? 60 : 30);
        if (boon.rarity().equals("rare") || boon.rarity().equals("epic")) weight += luck;
        return Math.max(0.01, weight);
    }

    // Vitality and the Copper Set's hearts, for the whole run
    void runHealth(Player player, GauntletProfile profile) {
        setModifier(player, Attribute.MAX_HEALTH, TALENT_HEALTH, talentTotal(profile, "health") + setTotal(profile, "health"),
                AttributeModifier.Operation.ADD_NUMBER);
    }

    // Bulwark and the Netherite Set: absorption hearts at the start of every floor
    void floorAbsorption(Player player, Member member) {
        int absorb = (int) Math.round(boonTotal(member, "absorb") + setTotal(manager.profile(player), "absorb"));
        if (absorb <= 0) return;
        setModifier(player, Attribute.MAX_ABSORPTION, ABSORB_BOON, absorb, AttributeModifier.Operation.ADD_NUMBER);
        player.setAbsorptionAmount(absorb);
    }

    // Vitality boons and the altars' hearts, Swiftness and Mending
    void applyBoons(Player player, Member member) {
        setModifier(player, Attribute.MAX_HEALTH, HEALTH_BOON, boonTotal(member, "health") + member.altarHealth, AttributeModifier.Operation.ADD_NUMBER);
        setModifier(player, Attribute.MOVEMENT_SPEED, SPEED_BOON, boonTotal(member, "speed") / 100, AttributeModifier.Operation.ADD_SCALAR);
        int regen = (int) Math.round(boonTotal(member, "regen"));
        player.removePotionEffect(PotionEffectType.REGENERATION);
        if (regen > 0) player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, PotionEffect.INFINITE_DURATION, regen - 1, true, false));
    }

    // Everything a run gave, gone when it ends
    void clearBoons(Player player) {
        setModifier(player, Attribute.MAX_HEALTH, HEALTH_BOON, 0, AttributeModifier.Operation.ADD_NUMBER);
        setModifier(player, Attribute.MAX_HEALTH, TALENT_HEALTH, 0, AttributeModifier.Operation.ADD_NUMBER);
        setModifier(player, Attribute.MOVEMENT_SPEED, SPEED_BOON, 0, AttributeModifier.Operation.ADD_SCALAR);
        setModifier(player, Attribute.MAX_ABSORPTION, ABSORB_BOON, 0, AttributeModifier.Operation.ADD_NUMBER);
        player.setAbsorptionAmount(0);
        for (PotionEffect effect : player.getActivePotionEffects()) player.removePotionEffect(effect.getType());
    }

    private static void setModifier(Player player, Attribute attribute, NamespacedKey key, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(key);
        if (amount != 0) instance.addModifier(new AttributeModifier(key, amount, operation, EquipmentSlotGroup.ANY));
    }
}
