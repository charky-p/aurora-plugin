package org.charky.aurora.core.data;

import org.charky.aurora.common.util.TextUtils;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.loot.LootPool;
import org.charky.aurora.core.models.MobModel;
import org.charky.aurora.features.spawner.MobData;

import java.util.*;
import java.util.function.Predicate;
import java.util.logging.Logger;

// Builds mobs from their models: equipment, attributes and drops. Gear they drop
// is also listed for the Armory
public class MobLoader {
    private final Logger logger;
    private final Map<String, ItemStack> items;
    private final LootPoolBuilder loot;
    private final Predicate<String> isResource;

    public MobLoader(Logger logger, Map<String, ItemStack> items, LootPoolBuilder loot, Predicate<String> isResource) {
        this.logger = logger;
        this.items = items;
        this.loot = loot;
        this.isResource = isResource;
    }

    public void load(Map<String, MobModel> data, Map<String, MobData> mobs, Map<String, Component> armory) {
        load(data, mobs, armory, new java.util.HashMap<>());
    }

    // As above, also noting each mob's rider (the rider column) in riders
    public void load(Map<String, MobModel> data, Map<String, MobData> mobs, Map<String, Component> armory,
                     Map<String, String> riders) {
        data.forEach((id, model) -> {
            if (model.rider != null && !model.rider.isBlank()) riders.put(id.toLowerCase(), model.rider.toLowerCase());
            EntityType type = entityType(model.entity);
            if (type == null || type.getEntityClass() == null) {
                logger.severe("Mob '" + id + "': unknown entity '" + model.entity + "', skipped");
                return;
            }

            Component displayName = TextUtils.parse(model.display);

            // Every pool rolls, so a mob with both drop lists gets both, and a mob
            // with none simply drops nothing. Looting counts past the mob's density,
            // like Fortune past a block's, and a resource that comes to 0 is left out
            List<LootPool> pools = loot.build(id, model.independent, model.choices, true);
            int density = model.density;
            LootPool drops = (looting, luck) -> pools.stream()
                    .flatMap(pool -> pool.roll(looting - density, luck).stream())
                    .filter(drop -> drop.getAmount() > 0)
                    .toList();

            mobs.put(id.toLowerCase(), new MobData(id, type, displayName,
                    model.health, model.defence, model.attack, model.attack_cooldown, model.damage, model.density,
                    equipment(model), attributes(id, model), model.glowing, drops));
            addArmoryDrops(model, displayName, armory);
        });
    }

    // By registry key, with the old name lookup kept for ids that differ from it
    @SuppressWarnings("deprecation")
    private static EntityType entityType(String name) {
        if (name == null) return null;
        NamespacedKey key = NamespacedKey.fromString(name.toLowerCase());
        EntityType type = key == null ? null : Registry.ENTITY_TYPE.get(key);
        return type != null ? type : EntityType.fromName(name);
    }

    private Map<EquipmentSlot, ItemStack> equipment(MobModel model) {
        Map<EquipmentSlot, ItemStack> equipment = new HashMap<>();
        if (model.equip == null) return equipment;

        equip(equipment, EquipmentSlot.HEAD, model.equip.head);
        equip(equipment, EquipmentSlot.CHEST, model.equip.chest);
        equip(equipment, EquipmentSlot.LEGS, model.equip.legs);
        equip(equipment, EquipmentSlot.FEET, model.equip.feet);
        equip(equipment, EquipmentSlot.HAND, model.equip.hand);
        equip(equipment, EquipmentSlot.OFF_HAND, model.equip.off_hand);
        return equipment;
    }

    // An Aurora item by id, or a plain vanilla one by material in capitals (hand: BOW).
    // Vanilla ones are unbreakable: a helmet that keeps a zombie from burning loses
    // durability every tick in the sun and would be gone in seconds
    private void equip(Map<EquipmentSlot, ItemStack> equipment, EquipmentSlot slot, String itemId) {
        if (itemId == null) return;
        if (items.containsKey(itemId)) {
            equipment.put(slot, items.get(itemId));
            return;
        }
        Material material = Material.matchMaterial(itemId);
        if (material == null || !material.isItem()) return;
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> meta.setUnbreakable(true));
        equipment.put(slot, item);
    }

    private Map<Attribute, Double> attributes(String id, MobModel model) {
        Map<Attribute, Double> attributes = new HashMap<>();
        if (model.attributes == null) return attributes;

        for (MobModel.AttributeEntry entry : model.attributes) {
            // Namespaced keys must be lowercase
            NamespacedKey key = NamespacedKey.fromString(entry.attr.toLowerCase());
            Attribute attribute = (key == null) ? null : Registry.ATTRIBUTE.get(key);
            if (attribute == null) {
                logger.warning("Mob '" + id + "': unknown attribute '" + entry.attr + "'");
                continue;
            }
            attributes.put(attribute, entry.value);
        }
        return attributes;
    }

    // Every gear drop is unlockable in the Armory, the first mob listed claims it
    private void addArmoryDrops(MobModel model, Component mobName, Map<String, Component> armory) {
        List<String> ids = new ArrayList<>();
        if (model.independent != null) model.independent.forEach(drop -> ids.add(drop.id));
        if (model.choices != null) model.choices.options.forEach(choice -> ids.add(choice.id));

        for (String id : ids) {
            if (items.containsKey(id) && !isResource.test(id)) armory.putIfAbsent(id, mobName);
        }
    }
}
