package com.thelads.core.client.killbanner;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The skins' extra particles (KillBannerExtras), 0.6 s into the banner. */
class KillBannerExtrasTest {
    private static KillBannerPlayer.Layers at(KillBannerStyle style, int kills) {
        return KillBannerPlayer.layers(style, kills, 0.6, 3.0, false);
    }

    private static List<KillBannerExtras.Quad> behind(KillBannerStyle style, int kills) {
        return checked(KillBannerExtras.behind(style, 0, kills, at(style, kills)));
    }

    private static List<KillBannerExtras.Quad> front(KillBannerStyle style, int kills) {
        return checked(KillBannerExtras.front(style, 0, kills, at(style, kills)));
    }

    private static List<KillBannerExtras.Quad> checked(List<KillBannerExtras.Quad> quads) {
        for (KillBannerExtras.Quad q : quads) {
            assertTrue(Float.isFinite(q.x()) && Float.isFinite(q.y()) && Float.isFinite(q.size()) && Float.isFinite(q.degrees()), q.toString());
            assertTrue(q.alpha() >= 0 && q.alpha() <= 1, q.toString());
            assertNotNull(KillBannerExtras.class.getResource("/assets/theladscore/killbanner/" + q.asset()), q.asset());
        }
        return quads;
    }

    @Test
    void ayakashiHasATailAKillAndBlood() {
        assertEquals(2, front(KillBannerStyle.AYAKASHI, 1).size(), "body and tip");
        assertEquals(10, front(KillBannerStyle.AYAKASHI, 5).size());
        assertTrue(behind(KillBannerStyle.AYAKASHI, 5).size() > behind(KillBannerStyle.AYAKASHI, 1).size());
        assertFalse(behind(KillBannerStyle.AYAKASHI, 1).isEmpty());
    }

    @Test
    void bubblegumSplattersMoreEachKill() {
        assertFalse(behind(KillBannerStyle.BUBBLEGUMDEATHWISH, 1).isEmpty());
        assertTrue(behind(KillBannerStyle.BUBBLEGUMDEATHWISH, 5).size() > behind(KillBannerStyle.BUBBLEGUMDEATHWISH, 1).size());
        assertTrue(front(KillBannerStyle.BUBBLEGUMDEATHWISH, 1).isEmpty(), "the flash is over by 0.6 s");
    }

    @Test
    void bubblegumFlashesItsEmblemAsTheMarkLands() {
        for (KillBannerStyle style : new KillBannerStyle[] {KillBannerStyle.BUBBLEGUMDEATHWISH, KillBannerStyle.BUBBLEGUMDEATHWISH2,
                KillBannerStyle.BUBBLEGUMDEATHWISH3, KillBannerStyle.BUBBLEGUMDEATHWISH4}) {
            KillBannerPlayer.Layers l = at(style, 1);
            double mark = 0.6 - l.fx();
            List<KillBannerExtras.Quad> flash = checked(KillBannerExtras.front(style, 0, 1,
                KillBannerPlayer.layers(style, 1, mark + 0.1, 3.0, false)));
            assertEquals(2, flash.size(), style.name());
            assertTrue(flash.get(0).asset().endsWith("emblem.png") && flash.get(0).alpha() > .5f, flash.toString());
        }
    }

    @Test
    void championsGlowAndThrowShards() {
        assertEquals(1, behind(KillBannerStyle.CHAMPIONS2024, 1).size());
        assertTrue(behind(KillBannerStyle.CHAMPIONS2024, 5).get(0).size() > behind(KillBannerStyle.CHAMPIONS2024, 1).get(0).size());
        assertTrue(behind(KillBannerStyle.CHAMPIONS2024, 5).get(0).alpha() < behind(KillBannerStyle.CHAMPIONS2024, 4).get(0).alpha(),
            "no halo stacked on the five-kill art");
        assertFalse(front(KillBannerStyle.CHAMPIONS2024, 1).isEmpty());
        assertTrue(front(KillBannerStyle.CHAMPIONS2024, 5).size() > front(KillBannerStyle.CHAMPIONS2024, 1).size());
        assertEquals(1, behind(KillBannerStyle.CHAMPIONS2025, 3).size());
        for (KillBannerStyle style : new KillBannerStyle[] {KillBannerStyle.CHAMPIONS2021, KillBannerStyle.CHAMPIONS2022,
                KillBannerStyle.CHAMPIONS2023}) {
            assertTrue(behind(style, 5).isEmpty(), "no golden glow behind the older Champions badges");
            assertFalse(front(style, 5).isEmpty(), "they keep their shards");
        }
    }

    @Test
    void otherSkinsHaveNoneAndAMomentAlwaysDrawsTheSame() {
        assertTrue(behind(KillBannerStyle.DEFAULT, 5).isEmpty());
        assertTrue(front(KillBannerStyle.DEFAULT, 5).isEmpty());
        for (KillBannerStyle style : new KillBannerStyle[] {KillBannerStyle.AYAKASHI, KillBannerStyle.BUBBLEGUMDEATHWISH, KillBannerStyle.CHAMPIONS2024}) {
            assertEquals(behind(style, 3), behind(style, 3));
            assertEquals(front(style, 3), front(style, 3));
        }
    }
}
