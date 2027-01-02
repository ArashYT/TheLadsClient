package com.thelads.core.v26_2.speed.wgb;

import com.thelads.core.perf.speed.SpeedFeature;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.levelgen.Beardifier;

/** Whether the faster paths of worldgen.region may run. Each answer is found once, when its class is first in use. */
public final class RegionFit {
    private RegionFit() {}

    public static boolean region() {
        return SpeedFeature.WORLDGEN_REGION.on() && Region.OURS;
    }

    public static boolean beard() {
        return SpeedFeature.WORLDGEN_REGION.on() && Beard.OURS;
    }

    private static final class Region {
        static final boolean OURS = !OtherMods.change(WorldGenRegion.class);
    }

    private static final class Beard {
        static final boolean OURS = !OtherMods.change(Beardifier.class);
    }
}
