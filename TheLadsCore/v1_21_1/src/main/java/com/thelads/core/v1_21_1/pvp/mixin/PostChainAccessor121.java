package com.thelads.core.v1_21_1.pvp.mixin;

import java.util.List;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** ScreenEffects121 sets its chains' uniforms pass by pass. */
@Mixin(PostChain.class)
public interface PostChainAccessor121 {
    @Accessor("passes")
    List<PostPass> lads$passes();
}
