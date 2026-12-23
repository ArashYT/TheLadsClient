package com.thelads.core.v1_21_1.perf;

import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.minecraft.world.item.Item;

/**
 * Keeps the finished furnace fuel map. Fabric API re-applies its whole fuel registry on every
 * AbstractFurnaceBlockEntity.getFuel() call, so a caller that asks once per item (JEI on world join, over 40 s
 * in a 270-mod pack) pays it thousands of times. Cleared when tags load, the registry changes or vanilla
 * invalidates its own cache. -Dthelads.fuelCache=false turns it off.
 */
public final class FuelCache121 {
    public static final boolean ENABLED = !"false".equals(System.getProperty("thelads.fuelCache"));
    public static volatile Map<Item, Integer> map;

    static {
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> map = null);
    }

    private FuelCache121() {
    }
}
