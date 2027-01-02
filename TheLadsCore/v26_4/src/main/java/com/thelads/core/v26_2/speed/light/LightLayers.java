package com.thelads.core.v26_2.speed.light;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;

/** On the game's light maps, for publishing them without a full copy. */
public interface LightLayers {
    /** The map for a copy of this; null: clone it as the game does. */
    Long2ObjectOpenHashMap<DataLayer> lads$speed$light$publish(Long2ObjectOpenHashMap<DataLayer> map);

    /** Hands the changes that belong to that map to the finished copy. */
    void lads$speed$light$handTo(Object copy);

    void lads$speed$light$changes(Long2ObjectOpenHashMap<DataLayer> changes);
}
