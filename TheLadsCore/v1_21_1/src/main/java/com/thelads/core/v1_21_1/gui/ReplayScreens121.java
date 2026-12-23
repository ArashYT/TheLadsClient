package com.thelads.core.v1_21_1.gui;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/**
 * Optional bridge to the installed replay mod's browser (Flashback, which 1.21.1 ships, else the Replay Mod). Recording and playback
 * stay owned by that mod; Lads only offers its replay viewer from the title and pause screens.
 */
public final class ReplayScreens121 {
    private static final String FLASHBACK = "flashback";
    private static final String REPLAY_MOD = "replaymod";

    private ReplayScreens121() {}

    public static boolean available() {
        return FabricLoader.getInstance().isModLoaded(FLASHBACK) || FabricLoader.getInstance().isModLoaded(REPLAY_MOD);
    }

    public static void open(Screen parent) {
        if (!available()) return;
        PauseMultiplayer121.leaveAndOpen(parent, "Replays", () -> {
            Minecraft mc = Minecraft.getInstance();
            boolean flashback = FabricLoader.getInstance().isModLoaded(FLASHBACK);
            String name = flashback ? "Flashback" : "Replay Mod";
            try {
                if (flashback) {
                    mc.setScreen((Screen) Class.forName("com.moulberry.flashback.screen.select_replay.SelectReplayScreen")
                        .getConstructor(Screen.class).newInstance(new TitleScreen()));
                    return;
                }
                Class<?> modClass = Class.forName("com.replaymod.replay.ReplayModReplay");
                Object mod = modClass.getField("instance").get(null);
                Class<?> viewer = Class.forName("com.replaymod.replay.gui.screen.GuiReplayViewer");
                Object screen = viewer.getConstructor(modClass).newInstance(mod);
                viewer.getMethod("display").invoke(screen);
            } catch (ReflectiveOperationException | LinkageError failure) {
                org.slf4j.LoggerFactory.getLogger("TheLadsCore").warn("{}'s replay browser could not open", name, failure);
                mc.setScreen(new AlertScreen(() -> mc.setScreen(new TitleScreen()),
                    Component.literal("Replays unavailable"), Component.literal("The installed " + name + " could not open its replay browser.")));
            }
        });
    }
}
