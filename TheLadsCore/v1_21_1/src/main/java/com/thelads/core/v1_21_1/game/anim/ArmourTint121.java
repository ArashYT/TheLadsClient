package com.thelads.core.v1_21_1.game.anim;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * 1.7 Animations' Red armour on hurt: armour is drawn without the hurt overlay, so a hurt body's red reaches it as a vertex colour.
 * This buffer source stands in for the real one while an armour layer draws and reddens the armour pieces' vertices only.
 */
public final class ArmourTint121 implements MultiBufferSource {
    private final MultiBufferSource delegate;

    public ArmourTint121(MultiBufferSource delegate) {
        this.delegate = delegate;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        VertexConsumer buffer = delegate.getBuffer(type);
        float tint = NativeOldAnimations121.armourGreenBlue();
        // RenderType.toString() is "RenderType[armor_cutout_no_cull:...]": the armour pieces; trims and glint keep their colours.
        return tint < 1 && type.toString().contains("armor_cutout_no_cull") ? new Tinted(buffer, tint) : buffer;
    }

    private record Tinted(VertexConsumer delegate, float tint) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { delegate.addVertex(x, y, z); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { delegate.setColor(r, Math.round(g * tint), Math.round(b * tint), a); return this; }
        @Override public VertexConsumer setUv(float u, float v) { delegate.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { delegate.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { delegate.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { delegate.setNormal(x, y, z); return this; }
    }
}
