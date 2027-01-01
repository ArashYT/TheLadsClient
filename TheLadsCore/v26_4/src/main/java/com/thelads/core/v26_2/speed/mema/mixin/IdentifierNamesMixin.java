package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedNames;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Swaps the two texts of a new id for shared ones before they are stored; the fields stay final. */
@SpeedMixin(feature = "mem.ids", rivals = {"ferritecore", "modernfix"})
@Mixin(Identifier.class)
abstract class IdentifierNamesMixin {
    @ModifyVariable(method = "<init>(Ljava/lang/String;Ljava/lang/String;)V", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private static String lads$speed$mema$namespace(String namespace) {
        return SharedNames.namespace(namespace);
    }

    @ModifyVariable(method = "<init>(Ljava/lang/String;Ljava/lang/String;)V", at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private static String lads$speed$mema$path(String path) {
        return SharedNames.path(path);
    }
}
