package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.config.PackProfile;
import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Sunflower MC: hide Jade's Narrate keybind from Controls -> Key Binds. */
@Mixin(KeyBindsList.class)
public abstract class PackNarratorKeyBindsListMixin {
    @WrapOperation(
        method = "<init>",
        at = @At(value = "INVOKE", target = "Lorg/apache/commons/lang3/ArrayUtils;clone([Ljava/lang/Object;)[Ljava/lang/Object;", remap = false),
        require = 1)
    private Object[] lads$packFilterNarratorKeyBinds(Object[] original, Operation<Object[]> clone) {
        Object[] cloned = clone.call((Object) original);
        if (!PackProfile.active() || !(cloned instanceof KeyMapping[] keys)) return cloned;
        return Arrays.stream(keys)
            .filter(k -> k != null && !"key.jade.narrate".equals(k.getName()))
            .toArray(KeyMapping[]::new);
    }
}
