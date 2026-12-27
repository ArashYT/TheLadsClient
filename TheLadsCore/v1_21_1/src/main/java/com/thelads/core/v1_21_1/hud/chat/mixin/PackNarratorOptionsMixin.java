package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.thelads.core.config.PackProfile;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.NarratorStatus;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sunflower MC: keep narrator, narrator hotkey, onboarding screen, and Jade's narrate key permanently disabled. */
@Mixin(Options.class)
public abstract class PackNarratorOptionsMixin {
    @Shadow public boolean onboardAccessibility;
    @Shadow @Final private OptionInstance<NarratorStatus> narrator;
    @Shadow @Final private OptionInstance<Boolean> narratorHotkey;
    @Shadow @Final public KeyMapping[] keyMappings;

    @Inject(method = "<init>", at = @At("TAIL"), require = 1)
    private void lads$packInitDisableNarrator(CallbackInfo ci) {
        lads$enforcePackNarratorOff();
    }

    @Inject(method = "load", at = @At("TAIL"), require = 1)
    private void lads$packLoadDisableNarrator(CallbackInfo ci) {
        lads$enforcePackNarratorOff();
    }

    @Inject(method = "setKey", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packBlockJadeNarrateRebind(KeyMapping mapping, InputConstants.Key key, CallbackInfo ci) {
        if (!PackProfile.active() || mapping == null || !"key.jade.narrate".equals(mapping.getName())) return;
        mapping.setKey(InputConstants.UNKNOWN);
        ci.cancel();
    }

    @Unique
    private void lads$enforcePackNarratorOff() {
        if (!PackProfile.active()) return;
        this.onboardAccessibility = false;
        if (Minecraft.getInstance() != null) {
            if (this.narrator != null) this.narrator.set(NarratorStatus.OFF);
            if (this.narratorHotkey != null) this.narratorHotkey.set(false);
        }
        if (this.keyMappings != null) {
            boolean changed = false;
            for (KeyMapping mapping : this.keyMappings) {
                if (mapping != null && "key.jade.narrate".equals(mapping.getName()) && !mapping.isUnbound()) {
                    mapping.setKey(InputConstants.UNKNOWN);
                    changed = true;
                }
            }
            if (changed) KeyMapping.resetMapping();
        }
    }
}
