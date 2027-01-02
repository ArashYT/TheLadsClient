package com.thelads.core.v26_2.speed.simb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "sim.chunkTick", rivals = {"lithium", "moonrise", "c2me", "servercore"})
@Mixin(Level.class)
public interface SpotDiceAccessor {
    @Accessor("randValue") int lads$speed$simb$randValue();

    @Accessor("randValue") void lads$speed$simb$randValue(int value);
}
