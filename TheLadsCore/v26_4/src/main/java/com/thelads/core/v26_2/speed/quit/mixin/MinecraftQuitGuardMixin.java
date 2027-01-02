package com.thelads.core.v26_2.speed.quit.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.quit.QuitGuard;
import java.io.File;
import net.minecraft.CrashReport;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Arms the guard: the hook as the game starts to run, the count as it starts to close. */
@SpeedMixin(feature = "quit.guard")
@Mixin(Minecraft.class)
abstract class MinecraftQuitGuardMixin {
    @Inject(method = "run()V", at = @At("HEAD"))
    private void lads$speed$quit$installGuard(CallbackInfo ci) {
        QuitGuard.install();
    }

    @Inject(method = "close()V", at = @At("HEAD"))
    private void lads$speed$quit$watchClose(CallbackInfo ci) {
        QuitGuard.watch("Minecraft.close did not finish, or a shutdown hook did not return");
    }

    @Inject(method = "saveReportAndShutdownSoundManager", at = @At("RETURN"))
    private static void lads$speed$quit$crashCode(Minecraft minecraft, File gameDirectory, CrashReport report, int code,
                                                  CallbackInfoReturnable<Integer> cir) {
        QuitGuard.crashing(cir.getReturnValue());
    }
}
