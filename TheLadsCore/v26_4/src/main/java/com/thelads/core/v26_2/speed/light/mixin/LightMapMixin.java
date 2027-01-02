package com.thelads.core.v26_2.speed.light.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.light.LightJournal;
import com.thelads.core.v26_2.speed.light.LightLayers;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The working map keeps a journal; a published one looks at its changes before the shared full copy. */
@SpeedMixin(feature = "light.snapshots", rivals = {"scalablelux", "starlight", "moonrise", "phosphor"})
@Mixin(DataLayerStorageMap.class)
public abstract class LightMapMixin implements LightLayers {
    @Unique private LightJournal lads$speed$light$journal;
    /** Set before the map is published and never changed after. */
    @Unique private Long2ObjectOpenHashMap<DataLayer> lads$speed$light$changes;

    @Override
    public Long2ObjectOpenHashMap<DataLayer> lads$speed$light$publish(Long2ObjectOpenHashMap<DataLayer> map) {
        if (lads$speed$light$changes != null) return LightJournal.joined(map, lads$speed$light$changes); // a copy of a copy
        if (!SpeedFeature.LIGHT_SNAPSHOTS.on()) {
            lads$speed$light$journal = null;
            return null;
        }
        try {
            if (lads$speed$light$journal == null) lads$speed$light$journal = new LightJournal();
            return lads$speed$light$journal.publish(map);
        } catch (Throwable t) {
            lads$speed$light$journal = null;
            SpeedFeature.fail(SpeedFeature.LIGHT_SNAPSHOTS, t);
            return null;
        }
    }

    @Override
    public void lads$speed$light$handTo(Object copy) {
        if (lads$speed$light$journal != null) ((LightLayers) copy).lads$speed$light$changes(lads$speed$light$journal.changes());
    }

    @Override
    public void lads$speed$light$changes(Long2ObjectOpenHashMap<DataLayer> changes) {
        lads$speed$light$changes = changes;
    }

    @ModifyExpressionValue(method = "getLayer", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;get(J)Ljava/lang/Object;"))
    private Object lads$speed$light$get(Object own, long section) {
        return lads$speed$light$changes == null ? own : LightJournal.layer(lads$speed$light$changes, section, (DataLayer) own);
    }

    @ModifyExpressionValue(method = "hasLayer", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;containsKey(J)Z"))
    private boolean lads$speed$light$has(boolean own, long section) {
        if (lads$speed$light$changes == null || !lads$speed$light$changes.containsKey(section)) return own;
        return LightJournal.layer(lads$speed$light$changes, section, null) != null;
    }

    @Inject(method = "setLayer", at = @At("RETURN"))
    private void lads$speed$light$set(long section, DataLayer layer, CallbackInfo ci) {
        if (lads$speed$light$journal != null) lads$speed$light$journal.wrote(section, layer);
    }

    @Inject(method = "copyDataLayer", at = @At("RETURN"))
    private void lads$speed$light$copied(long section, CallbackInfoReturnable<DataLayer> cir) {
        if (lads$speed$light$journal != null) lads$speed$light$journal.wrote(section, cir.getReturnValue());
    }

    @Inject(method = "removeLayer", at = @At("RETURN"))
    private void lads$speed$light$removed(long section, CallbackInfoReturnable<DataLayer> cir) {
        if (lads$speed$light$journal != null) lads$speed$light$journal.wrote(section, null);
    }
}
