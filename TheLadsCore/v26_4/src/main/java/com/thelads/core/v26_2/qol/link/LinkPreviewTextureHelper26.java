package com.thelads.core.v26_2.qol.link;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class LinkPreviewTextureHelper26 {
    private static final AtomicInteger COUNTER = new AtomicInteger();
    private static Identifier activeLocation = null;

    private LinkPreviewTextureHelper26() {}

    public static Identifier nextLocation() {
        return Identifier.fromNamespaceAndPath("theladscore", "link_preview_" + COUNTER.incrementAndGet());
    }

    public static synchronized void setActive(Identifier loc) {
        releaseActive();
        activeLocation = loc;
    }

    public static synchronized void releaseActive() {
        if (activeLocation != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(activeLocation);
            }
            activeLocation = null;
        }
    }
}
