package com.thelads.core.v1_21_1.ladsapi.ui.mixin;

import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** QA only (Audio121.qa): the engine behind the sound manager. */
@Mixin(SoundManager.class)
public interface SoundManagerQaAccessor121 {
    @Accessor("soundEngine")
    SoundEngine lads$backgroundSoundEngine();
}
