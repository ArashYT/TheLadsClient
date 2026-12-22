package com.thelads.core.v1_21_1.world.mixin;

import java.util.function.Supplier;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mutable;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** QA only (WorldQa121): the texture map behind PlayerInfo.getCapeLocation, to give the offline QA player a test cape. */
@Mixin(PlayerInfo.class)
public interface PlayerInfoTexturesAccessor {
    @Accessor("skinLookup") Supplier<PlayerSkin> lads$skinLookup();
    @Mutable @Accessor("skinLookup") void lads$setSkinLookup(Supplier<PlayerSkin> lookup);
}
