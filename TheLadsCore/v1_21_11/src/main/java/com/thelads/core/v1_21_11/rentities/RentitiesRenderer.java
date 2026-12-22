package com.thelads.core.v1_21_11.rentities;

import com.thelads.core.modules.ExtraModules;
import com.thelads.core.modules.RentitiesModule;
import java.io.File;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Rentities is not available on 1.21.11: the instanced renderer of the 26.x module needs per-instance vertex bindings and a
 * float texel buffer, and 1.21.11's blaze3d has neither. Entities always draw on the vanilla path; only the status line and
 * the Delete Mesh Cache button stay.
 */
public final class RentitiesRenderer {
    private static final Logger LOG = LoggerFactory.getLogger("TheLadsCore");

    private RentitiesRenderer() {}

    /** Called once at startup: cache folder, the Delete Mesh Cache button and the status line. */
    public static void init() {
        RentitiesMeshes.directory(new File(FabricLoader.getInstance().getConfigDir().toFile(), "theladscore/rentities"));
        RentitiesModule m = ExtraModules.RENTITIES;
        m.deleteCache.setAction(() -> {
            RentitiesMeshes.reset();
            int n = RentitiesMeshes.deleteFiles();
            LOG.info("[Lads] Rentities: deleted {} cached meshes", n);
        });
        m.status.setLabel(() -> "Off: not supported on Minecraft 1.21.11");
    }

    static void warn(String message) { LOG.warn("[Lads] Rentities: {}", message); }
}
