package com.thelads.core.v1_20_1.game.misc.mixin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * ViaFabricPlus and ReplayMod each carry their own ViaVersion with its tables at {@code assets/viaversion/data/}, under the
 * same names but in different formats. ViaFabricPlus asks the shared class loader, gets ReplayMod's file and gives up on the
 * table ("Error during mapping loading", 26 times a start), so blocks, items and sounds are wrong on servers of another
 * version. ViaFabricPlus now reads its own jar first. ReplayMod's relocated copy still finds its files and is not touched.
 */
@Pseudo
@Mixin(targets = "com.viaversion.viaversion.api.data.MappingDataLoader", remap = false)
public abstract class ViaVersionDataMixin {
    @Inject(method = "getResource", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void lads$ownTables(String name, CallbackInfoReturnable<InputStream> callback) {
        Path own = FabricLoader.getInstance().getModContainer("viafabricplus")
                .flatMap(mod -> mod.findPath("assets/viaversion/data/" + name)).orElse(null);
        if (own == null) return;
        try {
            callback.setReturnValue(Files.newInputStream(own));
        } catch (IOException ignored) {
            // the class loader's copy, as before
        }
    }
}
