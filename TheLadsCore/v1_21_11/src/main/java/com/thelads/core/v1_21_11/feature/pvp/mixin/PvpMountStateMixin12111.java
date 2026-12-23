package com.thelads.core.v1_21_11.feature.pvp.mixin;

import com.thelads.core.v1_21_11.feature.pvp.PvpVisuals12111;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Mount Opacity & Damage State on LivingEntityRenderState. */
@Mixin(LivingEntityRenderState.class)
public class PvpMountStateMixin12111 implements PvpVisuals12111.MountState, PvpVisuals12111.DamageState {
    @Unique
    private boolean lads$mount;
    @Unique
    private int lads$damageV = 3;

    @Override
    public boolean lads$mount() {
        return lads$mount;
    }

    @Override
    public void lads$mount(boolean mount) {
        lads$mount = mount;
    }

    @Override
    public int lads$damageV() {
        return lads$damageV;
    }

    @Override
    public void lads$damageV(int v) {
        lads$damageV = v;
    }
}
