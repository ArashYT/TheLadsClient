package com.thelads.core.v26_2.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.client.pack.PackFolderHelper;
import com.thelads.core.perf.PackDiscoveryCache;
import java.nio.file.Path;
import java.util.function.BiConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.server.packs.repository.FolderRepositorySource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.world.level.validation.DirectoryValidator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FolderRepositorySource.class)
public abstract class FolderRepositorySourceMixin {
    @Shadow
    public static void discoverPacks(Path folder, DirectoryValidator validator, BiConsumer<Path, Pack.ResourcesSupplier> consumer) {
        throw new AssertionError();
    }

    @Redirect(
        method = "lambda$loadPacks$0",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/packs/repository/Pack;readMetaAndCreate(Lnet/minecraft/server/packs/PackLocationInfo;Lnet/minecraft/server/packs/repository/Pack$ResourcesSupplier;Lnet/minecraft/server/packs/PackType;Lnet/minecraft/server/packs/PackSelectionConfig;)Lnet/minecraft/server/packs/repository/Pack;"
        )
    )
    private Pack ladsCachedReadMetaAndCreate(
            PackLocationInfo location,
            Pack.ResourcesSupplier resources,
            PackType packType,
            PackSelectionConfig selectionConfig,
            @Local(argsOnly = true) Path path) {
        if (!PackDiscoveryCache.isEnabled()) {
            return Pack.readMetaAndCreate(location, resources, packType, selectionConfig);
        }
        PackFormat format = SharedConstants.getCurrentVersion().packVersion(packType);
        Pack.Metadata meta = PackDiscoveryCache.getOrCompute(
                path,
                packType.getDirectory(),
                () -> Pack.readPackMetadata(location, resources, format, packType));
        return meta != null ? new Pack(location, resources, meta, selectionConfig) : null;
    }

    @Inject(method = "discoverPacks", at = @At("TAIL"))
    private static void ladsDiscoverSubfolders(Path folder, DirectoryValidator validator, BiConsumer<Path, Pack.ResourcesSupplier> consumer, CallbackInfo ci) {
        try (var stream = java.nio.file.Files.newDirectoryStream(folder)) {
            for (Path child : stream) {
                if (PackFolderHelper.isFolder(child)) {
                    discoverPacks(child, validator, consumer);
                }
            }
        } catch (Throwable ignored) {}
    }

    @Inject(method = "nameFromPath", at = @At("HEAD"), cancellable = true)
    private static void ladsNameFromPath(Path path, CallbackInfoReturnable<String> cir) {
        String rel = PackFolderHelper.getRelativePackPath(path);
        if (!rel.isEmpty() && !rel.equals(path.getFileName().toString())) {
            cir.setReturnValue(rel);
        }
    }
}
