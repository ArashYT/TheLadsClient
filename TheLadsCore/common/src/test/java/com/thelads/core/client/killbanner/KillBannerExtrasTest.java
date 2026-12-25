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
        assertTrue(front(KillBannerStyle.BUBBLEGUMDEATHWISH, 5).isEmpty());
    }

    @Test
    void championsGlowAndThrowShards() {
        assertEquals(1, behind(KillBannerStyle.CHAMPIONS2024, 1).size());
        assertTrue(behind(KillBannerStyle.CHAMPIONS2024, 5).get(0).size() > behind(KillBannerStyle.CHAMPIONS2024, 1).get(0).size());
        assertFalse(front(KillBannerStyle.CHAMPIONS2024, 1).isEmpty());
        assertTrue(front(KillBannerStyle.CHAMPIONS2024, 5).size() > front(KillBannerStyle.CHAMPIONS2024, 1).size());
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
