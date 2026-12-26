package com.thelads.core.client;

import com.thelads.core.client.killbanner.KillBannerStyle;
import com.thelads.core.client.killbanner.KillBanners;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The HEADSHOT label's box: the skin's PrimaryColor, as the game tints its headshot background and its pips. */
class KillBannerHeadshotTest {
    @Test
    void everySkinsBoxIsItsPipColour() {
        for (KillBannerStyle style : KillBannerStyle.values())
            for (int v = 0; v < style.variantNames.length; v++)
                assertEquals(style.accent(v), style.headshotBox(v), style.id + " v" + v);
        assertEquals(0x70EF5F, KillBannerStyle.ONI.headshotBox(0));
        assertEquals(0xC80000, KillBannerStyle.REAVER.headshotBox(1), "Reaver's red variant");
        assertEquals(.3f, KillBannerStyle.HEADSHOT_BOX_ALPHA, "drawn at the game's 0.3 over the backdrop");
    }

    @Test
    void theOptionalArtIsOnlyWhereTheGameHasIt() {
        assertNotNull(KillBannerStyle.ONI.pipUpAsset(0), "Oni ships its Up pip texture");
        assertNull(KillBannerStyle.ONI.headshotEmblemAsset(0), "and has no headshot badge");
        assertNotNull(KillBannerStyle.HOLOMERIDIAN.headshotEmblemAsset(0), "Holo Meridian (Sea of Stars) swaps its emblem on a headshot");
        assertNotNull(KillBannerStyle.HOLOMERIDIAN.headshotEmblemAsset(3));
        assertNotNull(KillBannerStyle.ONIEP6.pipUpAsset(0), "a skin on shared art finds its donor's");
        assertNull(KillBannerStyle.CHAMPIONS2024.pipUpAsset(0), "a Banner Swap skin has no pips");
    }

    @Test
    void holoMeridianPlaysItsOwnHeadshotSounds() throws Exception {
        for (int n = 1; n <= 5; n++) {
            assertEquals("theladscore:holomeridian_kill_" + n, KillBanners.soundEvent(KillBannerStyle.HOLOMERIDIAN, 0, n, false));
            assertEquals("theladscore:holomeridian_headshot_" + n, KillBanners.soundEvent(KillBannerStyle.HOLOMERIDIAN, 2, n, true));
            assertNotNull(getClass().getResource("/assets/theladscore/sounds/killbanner/holomeridian-headshot-" + n + ".ogg"));
        }
        assertEquals("theladscore:holomeridian_headshot_5", KillBanners.soundEvent(KillBannerStyle.HOLOMERIDIAN, 0, 9, true), "past an ace");
        assertEquals("theladscore:oni_kill_2", KillBanners.soundEvent(KillBannerStyle.ONI, 0, 2, true), "a skin without headshot sounds keeps its kill sound");
        String json;
        try (java.io.InputStream in = getClass().getResourceAsStream("/assets/theladscore/sounds.json")) {
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        for (int n = 1; n <= 5; n++) {
            assertTrue(json.contains("\"holomeridian_headshot_" + n + "\""), "sounds.json has headshot " + n);
            assertTrue(json.contains("\"theladscore:killbanner/holomeridian-headshot-" + n + "\""));
        }
    }
}
