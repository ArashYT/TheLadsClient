package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.v1_21_1.perf.FuelCache121;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Priority above Fabric API's, so the map is stored after its fuels are applied (see {@link FuelCache121}). */
@Mixin(value = AbstractFurnaceBlockEntity.class, priority = 1500)
public abstract class FuelCacheMixin121 {
    @Inject(method = "getFuel", at = @At("HEAD"), cancellable = true)
    private static void lads$cachedFuel(CallbackInfoReturnable<Map<Item, Integer>> cir) {
        Map<Item, Integer> cached = FuelCache121.map;
        if (cached != null) cir.setReturnValue(cached);
    }

    @Inject(method = "getFuel", at = @At("RETURN"))
    private static void lads$storeFuel(CallbackInfoReturnable<Map<Item, Integer>> cir) {
        if (FuelCache121.ENABLED) FuelCache121.map = cir.getReturnValue();
    }

    @Inject(method = "invalidateCache", at = @At("HEAD"))
    private static void lads$invalidateFuel(CallbackInfo ci) {
        FuelCache121.map = null;
    }
}
