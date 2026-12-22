package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.v1_21_11.feature.crosshair.NativeCrosshair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class CrosshairHudMixin {
    @Inject(method="extractCrosshair",at=@At("HEAD"),cancellable=true,require=1)
    private void lads$crosshair(GuiGraphics graphics,DeltaTracker delta,CallbackInfo callback){
        if(com.thelads.core.client.ladsapi.ServerSettings.hideCrosshair()){callback.cancel();return;}
        if(NativeCrosshair.active()){NativeCrosshair.extract(graphics,delta);callback.cancel();}
    }
    @Inject(method="render",at=@At("TAIL"),require=1)
    private void lads$hiddenHudCrosshair(GuiGraphics graphics,DeltaTracker delta,CallbackInfo callback){
        if(Minecraft.getInstance().gui.isHidden()&&NativeCrosshair.active()&&!com.thelads.core.client.ladsapi.ServerSettings.hideCrosshair()&&NativeCrosshair.flag("Visible with Hidden HUD")&&!(Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.LevelLoadingScreen))NativeCrosshair.extract(graphics,delta);
    }
    @Inject(method="render",at=@At("TAIL"),require=1)
    private void lads$guiCursor(GuiGraphics graphics,DeltaTracker delta,CallbackInfo callback){
        com.thelads.core.v1_21_11.feature.GuiCursor12111.extract(graphics);
    }
}
