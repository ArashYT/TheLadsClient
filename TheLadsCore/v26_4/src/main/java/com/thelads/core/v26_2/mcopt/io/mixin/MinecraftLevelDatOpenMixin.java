package com.thelads.core.v26_2.mcopt.io.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Opening a world writes level.dat on the render thread, and IntegratedServer.initServer always writes it again before the
 * server is ready. The first write is skipped when it would only change LastPlayed; new, upgraded or changed worlds keep it.
 */
@Mixin(Minecraft.class)
abstract class MinecraftLevelDatOpenMixin {
    @Unique
    private static final boolean LADS$LEVEL_DAT_OPEN_SKIP =
            Boolean.parseBoolean(System.getProperty("lads.levelDatOpenSkip", "true"));

    @WrapOperation(method = "doWorldLoad", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;saveDataTag(Lnet/minecraft/world/level/storage/WorldData;)V"))
    private void lads$skipRedundantOpenSave(LevelStorageSource.LevelStorageAccess access, WorldData data, Operation<Void> original) {
        if (LADS$LEVEL_DAT_OPEN_SKIP && lads$onlyLastPlayedDiffers(access, data)) return;
        original.call(access, data);
    }

    @Unique
    private static boolean lads$onlyLastPlayedDiffers(LevelStorageSource.LevelStorageAccess access, WorldData data) {
        try {
            // vanilla's write would create a missing level.dat_old
            if (!Files.isRegularFile(access.getLevelDirectory().oldDataFile())) return false;
            if (!(access.getUnfixedDataTag(false).getValue() instanceof CompoundTag disk)) return false;
            CompoundTag next = data.createTag(null);
            // the open-time write stamps LastPlayed and drops singleplayer_uuid; the server's first save sets both again
            for (String stamp : new String[] {"LastPlayed", "singleplayer_uuid"}) {
                disk.remove(stamp);
                next.remove(stamp);
            }
            boolean same = disk.equals(next);
            if (same) {
                LoggerFactory.getLogger("TheLadsCore").info("Lads: level.dat write on world open skipped (unchanged)");
            } else {
                java.util.Set<String> keys = new java.util.TreeSet<>(disk.keySet());
                keys.addAll(next.keySet());
                keys.removeIf(key -> java.util.Objects.equals(disk.get(key), next.get(key)));
                LoggerFactory.getLogger("TheLadsCore").info("Lads: level.dat write on world open kept (world data changed: {})", keys);
            }
            return same;
        } catch (IOException | RuntimeException e) {
            return false; // new or unreadable level.dat: vanilla writes it
        }
    }
}
