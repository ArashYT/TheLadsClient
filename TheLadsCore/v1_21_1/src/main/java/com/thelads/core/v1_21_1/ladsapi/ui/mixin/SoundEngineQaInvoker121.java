package com.thelads.core.v1_21_1.ladsapi.ui.mixin;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** QA only (Audio121.qa): the volume the sound engine really plays an instance at. */
@Mixin(SoundEngine.class)
public interface SoundEngineQaInvoker121 {
    @Invoker("calculateVolume")
    float lads$volume(SoundInstance instance);
}
