package com.thelads.core.v1_21_1.gui;

import com.thelads.core.v1_21_1.social.FriendsScreen121;
import com.thelads.core.v1_21_1.social.HostScreen121;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;

/** Focused text-box check shared by keyboard and narrator mixins on 1.21.1. */
public final class ScreenTextGuard121 {
    private ScreenTextGuard121() {}

    public static boolean isEditingText(Screen screen) {
        if (screen == null) return false;
        GuiEventListener focused = screen.getFocused();
        while (focused instanceof ContainerEventHandler container) {
            focused = container.getFocused();
        }
        if (focused instanceof EditBox editBox && editBox.canConsumeInput()) return true;
        var path = screen.getCurrentFocusPath();
        if (path != null && path.component() instanceof EditBox pathEdit && pathEdit.canConsumeInput()) return true;
        if (screen instanceof net.minecraft.client.gui.screens.TitleScreen) return com.thelads.core.client.title.TitleOverlay.capturingText();
        if (screen instanceof FriendsScreen121 fs) return fs.isEditingText();
        if (screen instanceof HostScreen121 hs) return hs.isEditingText();
        if (screen instanceof LadsSettingsScreen121 ls) return ls.ui().isEditingText();
        if (screen instanceof DraggableHudScreen121 ds) return ds.ui().isEditingText();
        return screen instanceof QuickplayScreen121;
    }
}
