package com.thelads.core.v26_2.speed.boot;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.VMOption;
import com.thelads.core.perf.speed.SpeedFeature;
import java.lang.management.ManagementFactory;
import org.slf4j.LoggerFactory;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. Asks G1 to keep two thirds of the heap free after a collection instead of
 * 40%, so it grows early and collects less often. Only when neither the launcher nor the player chose a value.
 */
public final class G1Room {
    private static final String MIN = "MinHeapFreeRatio", MAX = "MaxHeapFreeRatio";
    private static final int PERCENT = 66;

    private G1Room() {}

    public static void apply() {
        if (!SpeedFeature.GC_G1_ROOM.on()) return;
        try {
            HotSpotDiagnosticMXBean vm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            if (vm == null || !Boolean.parseBoolean(vm.getVMOption("UseG1GC").getValue())) return;
            VMOption min = vm.getVMOption(MIN), max = vm.getVMOption(MAX);
            if (!min.isWriteable() || min.getOrigin() != VMOption.Origin.DEFAULT || max.getOrigin() != VMOption.Origin.DEFAULT) return;
            if (Integer.parseInt(min.getValue()) >= PERCENT || Integer.parseInt(max.getValue()) < PERCENT) return;
            vm.setVMOption(MIN, Integer.toString(PERCENT));
            LoggerFactory.getLogger("TheLadsCore").info("Lads speed: G1 keeps {}% of the heap free", PERCENT);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.GC_G1_ROOM, t);
        }
    }
}
