package com.thelads.core.v26_2.speed.mema;

import com.thelads.core.perf.speed.SpeedFeature;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

/**
 * mem.lazyModels. Method by vancevoj (Antimatter), rebuilt for Lads: the model of a block state is baked by vanilla's own code
 * when it is first asked for. New in this game version: baking reads the pixels of its textures, and a reload frees those of
 * the old texture sheet. So a set of models stops baking before its sheet goes, and is baked in full when nothing proves that
 * this class hears about that moment.
 */
public final class LazyModels {
    /** Loaded but not in use yet, and in use. */
    private static LazyMap<BlockState, ?, BlockStateModel> next, current;
    private static boolean sheetSeen;

    private LazyModels() {}

    /** The models to use in place of vanilla's finished map, or null to bake now. */
    public static synchronized <S> Map<BlockState, BlockStateModel> open(Map<BlockState, S> unbaked, BiFunction<BlockState, S, BlockStateModel> bake) {
        if (next != null) { // never came into use: a failed reload, or the hook that tells is missing
            next.close();
            next = null;
            SpeedFeature.fail(SpeedFeature.MEM_LAZY_MODELS, new IllegalStateException("the last set of models never came into use"));
        }
        if (!SpeedFeature.MEM_LAZY_MODELS.on()) return null;
        LazyMap<BlockState, S, BlockStateModel> models = new LazyMap<>(unbaked, bake);
        next = models;
        sheetSeen = false;
        return models;
    }

    /** The map ModelManager looks models up in, or null when {@code baked} is a finished one. */
    public static IdentityHashMap<BlockState, BlockStateModel> lookup(Map<BlockState, BlockStateModel> baked) {
        return baked instanceof LazyMap<BlockState, ?, BlockStateModel> lazy ? lazy.asIdentityMap() : null;
    }

    /** The loaded models are now in use. Their sheet was uploaded just before, which first clears the old one. */
    public static synchronized void inUse() {
        if (next == null) return;
        if (!sheetSeen) next.complete();
        if (current != null) current.close();
        current = next;
        next = null;
    }

    /** Before a sheet frees its pixels; waits for models being baked right now. */
    public static synchronized void sheetClearing(Identifier sheet) {
        if (!sheet.equals(TextureAtlas.LOCATION_BLOCKS) && !sheet.equals(TextureAtlas.LOCATION_ITEMS)) return;
        sheetSeen = true;
        if (current == null) return;
        // With no new set waiting, the current one stays in use under the new sheet and has to be finished.
        if (next == null && Minecraft.getInstance().isRunning()) current.complete();
        else current.close();
        current = null;
    }
}
