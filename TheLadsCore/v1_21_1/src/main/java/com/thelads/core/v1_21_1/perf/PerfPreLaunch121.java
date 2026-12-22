package com.thelads.core.v1_21_1.perf;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/** Runs before Minecraft's main class loads: what must be in place before the game starts logging and loading classes. */
public final class PerfPreLaunch121 implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        AsyncLogging121.install();
        EnumValuesHook121.install();
    }
}
