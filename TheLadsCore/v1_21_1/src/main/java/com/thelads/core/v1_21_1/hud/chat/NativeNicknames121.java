package com.thelads.core.v1_21_1.hud.chat;

import com.thelads.core.v1_21_1.hud.overlay.Nametags121;
import net.minecraft.network.chat.Component;

/**
 * Nametags renames (Your Display Name, Nicknames) for arriving chat and the tab list, display-only. The Nametags group can call
 * {@link #rename} on an entity's name tag text too.
 */
public final class NativeNicknames121 {
    private NativeNicknames121() {}

    /** The text with renamed players, each piece keeping its style; the same instance when nothing is renamed. */
    public static Component rename(Component text) {
        if (text == null) return null;
        return Nametags121.rename(text);
    }
}
