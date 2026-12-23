package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.v1_21_11.feature.VerticalBobState;
import net.minecraft.client.renderer.state.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(CameraRenderState.class)
public class VerticalBobStateMixin implements VerticalBobState {
    @Unique private float lads$verticalBob;
    @Override public float lads$verticalBob() { return lads$verticalBob; }
    @Override public void lads$verticalBob(float displacement) { lads$verticalBob = displacement; }
}
