package com.thelads.core.client;

import com.thelads.core.client.killbanner.KillBannerStyle;
import com.thelads.core.config.PackProfile;
import com.thelads.core.modules.KillBannerModule;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** An item's skin (KillBannerModule.overrideSkinId): it wins over every choice, and is never offered otherwise. */
class KillBannerOverrideTest {
    @AfterEach
    void reset() {
        KillBannerModule.overrideSkinId = () -> null;
        PackProfile.setForTest("");
    }

    @Test
    void theOverrideWinsOverTheRotatingPackSkin() {
        PackProfile.setForTest("arash-ryleigh");
        KillBannerModule module = new KillBannerModule();
        KillBannerModule.overrideSkinId = () -> "amethyst-bloom";
        var bloom = new KillBannerModule.Pick(KillBannerStyle.AMETHYST_BLOOM, 0, KillBannerStyle.AMETHYST_BLOOM);
        assertEquals(bloom, module.next(0));
        assertEquals(bloom, module.next(2 * KillBannerModule.PACK_SKIN_IDLE_NANOS));
        assertEquals(bloom, module.chosen());
    }

    @Test
    void noIdOrAnUnknownOneOrAFailingModLeavesTheChoice() {
        KillBannerModule module = new KillBannerModule();
        var reaver = module.chosen();
        assertSame(KillBannerStyle.REAVER, reaver.style());
        KillBannerModule.overrideSkinId = () -> "no-such-skin";
        assertEquals(reaver, module.next(0));
        KillBannerModule.overrideSkinId = () -> null;
        assertEquals(reaver, module.next(1));
        KillBannerModule.overrideSkinId = () -> { throw new NoClassDefFoundError("gone"); };
        assertEquals(reaver, module.next(2));
        assertEquals(reaver, module.chosen());
    }

    @Test
    void theItemsSkinIsNeverOffered() {
        assertFalse(KillBannerStyle.shown().contains(KillBannerStyle.AMETHYST_BLOOM));
        KillBannerModule module = new KillBannerModule();
        assertFalse(Arrays.asList(module.bannerStyle.getChoices()).contains("Amethyst Bloom"));
        assertFalse(Arrays.asList(module.customVisual.getChoices()).contains("Amethyst Bloom"));
    }
}
