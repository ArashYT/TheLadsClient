package com.thelads.core.v26_2.speed.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Whether GUI pictures are drawn by the game's own shader, which multiplies the texture with the colour and nothing else.
 * Only then does a black vignette leave every pixel as it was. False until the shaders are loaded.
 */
public final class PlainTint {
    private static final Identifier[] FILES = {
        Identifier.withDefaultNamespace("shaders/core/position_tex_color.vsh"),
        Identifier.withDefaultNamespace("shaders/core/position_tex_color.fsh"),
        Identifier.withDefaultNamespace("shaders/include/dynamictransforms.glsl"),
        Identifier.withDefaultNamespace("shaders/include/projection.glsl")
    };
    private static volatile boolean plain;

    private PlainTint() {}

    public static boolean plain() {
        return plain;
    }

    /** The shaders of the packs now in use were just put to work. */
    public static void shadersLoaded() {
        plain = false;
        ResourceManager packs = Minecraft.getInstance().getResourceManager();
        for (Identifier file : FILES) {
            if (packs.getResource(file).filter(found -> BuiltInPackSource.VANILLA_ID.equals(found.sourcePackId())).isEmpty()) return;
        }
        plain = true;
    }
}
