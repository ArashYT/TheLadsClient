package com.thelads.core.v26_2.speed.join.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads: the loading screen asks in every frame, not only in every tick, whether
 * the world is there. The switch includes the server gate: anywhere else the screen keeps vanilla's timing.
 */
@SpeedMixin(feature = "join.fastExit")
@Mixin(LevelLoadingScreen.class)
abstract class LoadingScreenFrameExitMixin extends Screen {
    @Shadow private LevelLoadTracker loadTracker;

    private LoadingScreenFrameExitMixin(Component title) {
        super(title);
    }

    /** Vanilla's loading screen inherits this one unchanged. */
    @Override
    public void update(DeltaTracker delta) {
        super.update(delta);
        if (!SpeedFeature.JOIN_FAST_EXIT.on()) return;
        loadTracker.tickClientLoad();
        if (loadTracker.isLevelReady()) onClose();
    }
}
