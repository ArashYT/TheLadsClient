package com.thelads.core.v1_21_1.feature;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point of the menus lane (title, pause, loading, settings, multiplayer, reconnect, screenshots): registers everything
 * the menu screens need at client start. Called by one line from TheLadsCoreClient121.
 */
public final class Menus121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore-1.21.1");

    private Menus121() {}

    public static void register() {
        LocalSkins121.initialize();
        NativeReconnect121.register();
        com.thelads.core.v1_21_1.feature.screenshots.ScreenshotViewer121.register();
        MenusQa121.register();
        UiQa121.register();
        KillBannerQa121.register();
        HudLayoutQa121.register();
        SoundsQa121.register();
        ActionBarQa121.register();
        ItemsQa121.register();
        FixesQa121.register();
        LOGGER.info("Lads menus (title, pause, loading, settings) registered for 1.21.1");
    }
}
