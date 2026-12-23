package com.thelads.core.v1_21_11;

import com.thelads.core.v1_21_11.feature.AsyncLogging;
import com.thelads.core.v1_21_11.feature.EnumValuesHook;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/** Runs before Minecraft's main class loads: what must be in place before the game starts logging and loading classes. */
public final class LadsPreLaunch implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        AsyncLogging.install();
        EnumValuesHook.install();
    }
}
