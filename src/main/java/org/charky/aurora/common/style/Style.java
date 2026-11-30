package org.charky.aurora.common.style;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.Modifying;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.charky.aurora.common.util.TextUtils;

import java.util.ArrayList;
import java.util.List;

// The one look of Aurora, so every menu, item and message reads the same.
//
// In any text, code or the CSVs:
//   <sc>Emerald Shop</sc>  small caps, the font of headings, names and titles
//   <accent>  aurora teal, the colour of Aurora itself
//   <deep>    aurora violet, its second colour
//   <action>  yellow, what a click or key does
//   <good> <bad>  green and red, yes and no
// Body text is gray and the values in it white. Menu titles and button names come
// out in small caps by themselves, see PagedMenu and GuiLoader
public final class Style {
    public static final TextColor ACCENT = TextColor.fromHexString("#91EAE4");
    public static final TextColor DEEP = TextColor.fromHexString("#7F7FD5");
    public static final TextColor ACTION = TextColor.fromHexString("#FFE14D");
    public static final TextColor GOOD = TextColor.fromHexString("#5DEB76");
    public static final TextColor BAD = TextColor.fromHexString("#FF5C5C");

    // The name of the game, as the chat prefix and the sidebar title show it
    public static final String BRAND = "<gradient:#7F7FD5:#91EAE4><b>ᴀᴜʀᴏʀᴀ</b></gradient>";

    // Small caps by letter. q and x have none that every font draws, so they stay
    private static final String PLAIN = "abcdefghijklmnopqrstuvwxyz";
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘqʀꜱᴛᴜᴠᴡxʏᴢ";

    // Every text component inside <sc> gets its letters swapped. MiniMessage visits the
    // children itself and adds them back, so each is returned without its own
    private static final Modifying SMALL_CAPS = (current, depth) -> {
        Component bare = current.children(List.of());
        return bare instanceof TextComponent text ? text.content(smallCaps(text.content())) : bare;
    };

    public static final TagResolver TAGS = TagResolver.builder()
            .tag("sc", SMALL_CAPS)
            .tag("accent", Tag.styling(ACCENT))
            .tag("deep", Tag.styling(DEEP))
            .tag("action", Tag.styling(ACTION))
            .tag("good", Tag.styling(GOOD))
            .tag("bad", Tag.styling(BAD))
            .build();

    // The game's own pictures drawn in text (no resource pack): the sunflower for Coins,
    // a purple prismarine shard for Essence. Textures every client has
    public static final Component COINS = sprite("minecraft:block/sunflower_front");
    // Essence: a prismarine shard tinted purple, if the client colours pictures in text
    public static final Component ESSENCE = sprite("minecraft:items", "minecraft:item/prismarine_shard")
            .color(TextColor.color(0xB388EB));

    private Style() {
    }

    public static Component sprite(String texture) {
        return sprite("minecraft:blocks", texture);
    }

    public static Component sprite(String atlas, String texture) {
        return Component.object(ObjectContents.sprite(Key.key(atlas), Key.key(texture)));
    }

    // Full blocks whose texture is not named after them: the side is what shows
    private static final java.util.Map<Material, String> BLOCK_TEXTURES = java.util.Map.ofEntries(
            java.util.Map.entry(Material.BASALT, "basalt_side"),
            java.util.Map.entry(Material.BONE_BLOCK, "bone_block_side"),
            java.util.Map.entry(Material.JUNGLE_WOOD, "jungle_log"),
            java.util.Map.entry(Material.STRIPPED_JUNGLE_WOOD, "stripped_jungle_log"),
            java.util.Map.entry(Material.PUMPKIN, "pumpkin_side"),
            java.util.Map.entry(Material.MELON, "melon_side"),
            java.util.Map.entry(Material.OCHRE_FROGLIGHT, "ochre_froglight_side"),
            java.util.Map.entry(Material.VERDANT_FROGLIGHT, "verdant_froglight_side"),
            java.util.Map.entry(Material.PEARLESCENT_FROGLIGHT, "pearlescent_froglight_side"),
            java.util.Map.entry(Material.QUARTZ_BLOCK, "quartz_block_side"),
            java.util.Map.entry(Material.HAY_BLOCK, "hay_block_side"),
            java.util.Map.entry(Material.GRASS_BLOCK, "grass_block_side"));
    // Flat items drawn from a block texture
    private static final java.util.Map<Material, String> FLAT_BLOCK_TEXTURES = java.util.Map.of(
            Material.COBWEB, "cobweb",
            Material.SUNFLOWER, "sunflower_front");

    // An item's own picture for text, null for one drawn as a model (a banner, a chest).
    // A full block shows its block texture, anything else its item texture
    public static Component icon(Material material) {
        if (material == null || !material.isItem()) return null;
        String name = material.getKey().getKey();
        if (FLAT_BLOCK_TEXTURES.containsKey(material)) return sprite("minecraft:block/" + FLAT_BLOCK_TEXTURES.get(material));
        if (material.isBlock() && material.isSolid()) {
            if (name.endsWith("_banner") || name.contains("chest") || name.endsWith("_bed")) return null;
            return sprite("minecraft:block/" + BLOCK_TEXTURES.getOrDefault(material, name));
        }
        return sprite("minecraft:items", "minecraft:item/" + name);
    }

    // Plain text in small caps: "Emerald Shop" -> "ᴇᴍᴇʀᴀʟᴅ ꜱʜᴏᴘ". Digits and symbols stay
    public static String smallCaps(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            int at = PLAIN.indexOf(Character.toLowerCase(c));
            out.append(at < 0 ? c : SMALL.charAt(at));
        }
        return out.toString();
    }

    // A number short enough for a sidebar: 950, 10.7K, 2.35M, 1.2B
    public static String compact(long number) {
        if (number < 1_000) return String.valueOf(number);
        String[] units = {"K", "M", "B", "T"};
        double value = number;
        int unit = -1;
        while (value >= 1_000 && unit < units.length - 1) {
            value /= 1_000;
            unit++;
        }
        String shown = value >= 100 ? String.format("%.0f", value) : value >= 10 ? String.format("%.1f", value) : String.format("%.2f", value);
        // 10.0K reads as 10K
        if (shown.contains(".")) shown = shown.replaceAll("0+$", "").replaceAll("\\.$", "");
        return shown + units[unit];
    }

    // Coins as they are shown: two decimals under 1,000 (0.01, 12.50), whole above
    public static String coins(double coins) {
        return Math.abs(coins) < 1_000 ? String.format("%,.2f", coins) : String.format("%,.0f", Math.floor(coins));
    }

    // What clicking does, the last line of a button: "CLICK to open"
    public static String action(String what) {
        return action("CLICK", what);
    }

    public static String action(String key, String what) {
        return "<action><b>" + key + "</b> <gray>" + what;
    }

    // A copy of a menu button with its click line under the lore, after a gap
    public static ItemStack withAction(ItemStack item, String what) {
        ItemStack copy = item.clone();
        copy.editMeta(meta -> {
            List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            if (!lore.isEmpty()) lore.add(Component.empty());
            lore.add(TextUtils.parse("<!italic>" + action(what)));
            meta.lore(lore);
        });
        return copy;
    }
}
