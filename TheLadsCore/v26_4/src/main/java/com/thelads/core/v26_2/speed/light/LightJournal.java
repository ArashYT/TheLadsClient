package com.thelads.core.v26_2.speed.light;

import com.thelads.core.perf.speed.SpeedFeature;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * What changed in a working light map since it was last copied in full. A published map is then that copy, which nobody
 * writes to again, plus a small table of the changes. Belongs to the thread that works on the map.
 */
public final class LightJournal {
    /** In the changes: this section has no light any more. */
    private static final DataLayer GONE = new DataLayer();
    private static final int CHECK_EVERY = 256;

    private Long2ObjectOpenHashMap<DataLayer> base; // null until the first full copy
    private Long2ObjectOpenHashMap<DataLayer> changes;
    private Long2ObjectOpenHashMap<DataLayer> published;
    private long copied;
    private int runs;

    /** {@code layer} null: removed. */
    public void wrote(long section, DataLayer layer) {
        if (base != null) changes.put(section, layer == null ? GONE : layer);
    }

    /** The map to publish for {@code map}; {@link #changes()} goes with it. */
    public Long2ObjectOpenHashMap<DataLayer> publish(Long2ObjectOpenHashMap<DataLayer> map) {
        if (base != null) {
            copied += changes.size();
            if (copied <= map.size()) {
                published = changes.isEmpty() ? null : changes.clone();
                if (++runs > 4 && runs % CHECK_EVERY != 0 || same(map)) return base;
                SpeedFeature.fail(SpeedFeature.LIGHT_SNAPSHOTS, new IllegalStateException("published light is not the working light"));
            }
        }
        base = map.clone();
        changes = new Long2ObjectOpenHashMap<>(); // a cleared one would stay as large, and so would its copies
        published = null;
        copied = 0;
        return base;
    }

    /** What was changed on top of the map {@link #publish} gave last; null for nothing. */
    public Long2ObjectOpenHashMap<DataLayer> changes() {
        return published;
    }

    /** {@code own}: what the full copy has for this section. */
    public static DataLayer layer(Long2ObjectOpenHashMap<DataLayer> changes, long section, DataLayer own) {
        DataLayer changed = changes.get(section);
        return changed == null ? own : changed == GONE ? null : changed;
    }

    /** One plain map again. */
    public static Long2ObjectOpenHashMap<DataLayer> joined(Long2ObjectOpenHashMap<DataLayer> base, Long2ObjectOpenHashMap<DataLayer> changes) {
        Long2ObjectOpenHashMap<DataLayer> all = base.clone();
        for (Long2ObjectMap.Entry<DataLayer> change : changes.long2ObjectEntrySet()) {
            if (change.getValue() == GONE) all.remove(change.getLongKey());
            else all.put(change.getLongKey(), change.getValue());
        }
        return all;
    }

    private boolean same(Long2ObjectOpenHashMap<DataLayer> map) {
        Long2ObjectOpenHashMap<DataLayer> all = joined(base, changes);
        if (all.size() != map.size()) return false;
        for (Long2ObjectMap.Entry<DataLayer> entry : map.long2ObjectEntrySet()) {
            if (all.get(entry.getLongKey()) != entry.getValue()) return false;
        }
        return true;
    }
}
