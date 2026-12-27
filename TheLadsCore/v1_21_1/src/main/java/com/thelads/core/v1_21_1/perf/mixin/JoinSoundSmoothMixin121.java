package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.v1_21_1.perf.JoinSmooth121;
import java.util.Map;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Defers background music and skips brand-new ambient/weather OGG decode bursts during the first 8 seconds
 * after joining a world or switching dimensions ({@link JoinSmooth121#inSoundDeferWindow()}). Never affects
 * player, block, hostile, neutral, voice, record, or UI sounds.
 *
 * <p>Kill switch: {@code -Dlads.joinSoundSmooth=false} (also respects {@code -Dlads.joinSmooth=false}).
 */
@Mixin(SoundEngine.class)
public abstract class JoinSoundSmoothMixin121 {
    @Unique private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("lads.joinSoundSmooth"));
    @Unique private static final int MUSIC_DEFER_TICKS = 160; // 8 seconds

    @Shadow @Final private Map<SoundInstance, Integer> queuedSounds;
    @Shadow public abstract void playDelayed(SoundInstance sound, int delayTicks);

    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void lads$smoothJoinSounds(SoundInstance sound, CallbackInfo ci) {
        if (!ENABLED || sound == null || !JoinSmooth121.inSoundDeferWindow()) return;
        SoundSource source = sound.getSource();
        if (source == SoundSource.MUSIC) {
            if (!this.queuedSounds.containsKey(sound)) {
                this.playDelayed(sound, MUSIC_DEFER_TICKS);
            }
            ci.cancel();
        } else if (source == SoundSource.AMBIENT || source == SoundSource.WEATHER) {
            // Biome/weather loops re-trigger naturally right after the 8s join settle window ends.
            ci.cancel();
        }
    }
}
