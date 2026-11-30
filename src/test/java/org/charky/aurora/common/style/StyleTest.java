package org.charky.aurora.common.style;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.charky.aurora.common.util.TextUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StyleTest {
    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void lettersBecomeSmallCapsAndTheRestStays() {
        assertEquals("ᴇᴍᴇʀᴀʟᴅ ꜱʜᴏᴘ", Style.smallCaps("Emerald Shop"));
        assertEquals("ᴍɪɴᴇ #3 - 1,250 ⛃", Style.smallCaps("MINE #3 - 1,250 ⛃"));
    }

    @Test
    void theScTagWorksThroughOtherTags() {
        Component text = TextUtils.parse("<sc><gold><b>Gold</b> Reef</gold></sc> stays");
        assertEquals("ɢᴏʟᴅ ʀᴇᴇꜰ stays", plain(text));
    }

    @Test
    void theColourTagsAreAurorasColours() {
        Component text = TextUtils.parse("<accent>a</accent><bad>b</bad><red>c");
        assertEquals(Style.ACCENT, text.children().get(0).color());
        assertEquals(Style.BAD, text.children().get(1).color());
        assertEquals(NamedTextColor.RED, text.children().get(2).color());
    }
}
