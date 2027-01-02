package com.thelads.core.v26_2.speed.light;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.level.chunk.DataLayer;
import org.junit.jupiter.api.Test;

class LightJournalTest {
    private record Published(Long2ObjectOpenHashMap<DataLayer> base, Long2ObjectOpenHashMap<DataLayer> changes, Long2ObjectOpenHashMap<DataLayer> plain) {}

    @Test
    void everyPublishedMapStaysWhatItWas() {
        Random random = new Random(11);
        LightJournal journal = new LightJournal();
        Long2ObjectOpenHashMap<DataLayer> map = new Long2ObjectOpenHashMap<>();
        List<Published> all = new ArrayList<>();
        int shared = 0;
        for (int round = 0; round < 600; round++) {
            for (int n = random.nextInt(round % 50 == 0 ? 300 : 6); n > 0; n--) {
                long section = random.nextInt(500);
                DataLayer layer = random.nextInt(4) == 0 ? null : new DataLayer(random.nextInt(16));
                if (layer == null) map.remove(section);
                else map.put(section, layer);
                journal.wrote(section, layer);
            }
            Long2ObjectOpenHashMap<DataLayer> base = journal.publish(map);
            if (!all.isEmpty() && all.getLast().base == base) shared++;
            all.add(new Published(base, journal.changes(), map.clone()));
        }
        assertTrue(shared > 300, "few maps shared: " + shared);
        for (Published one : all) {
            for (long section = 0; section < 500; section++) {
                DataLayer own = one.base.get(section);
                assertSame(one.plain.get(section), one.changes == null ? own : LightJournal.layer(one.changes, section, own));
            }
            if (one.changes != null) assertTrue(LightJournal.joined(one.base, one.changes).equals(one.plain));
        }
    }
}
