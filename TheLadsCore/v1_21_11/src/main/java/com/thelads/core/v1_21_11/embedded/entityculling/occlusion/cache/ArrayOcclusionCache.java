// OcclusionCulling by LogisticsCraft (MIT, commit 7a346ea), relocated by The Lads; see META-INF/lads-sources/entityculling/LICENSE.
package com.thelads.core.v1_21_11.embedded.entityculling.occlusion.cache;

import java.util.Arrays;

public class ArrayOcclusionCache implements OcclusionCache {

    private final int reachX2;
    private final byte[] cache;
    private int positionKey;
    private int entry;
    private int offset;
    // Lads: the entries written since the last reset; reset zeroes only those (every other entry is still 0).
    // More than fit in the list: reset zeroes everything.
    private final int[] written;
    private int writtenCount;

    public ArrayOcclusionCache(int reach) {
        this.reachX2 = reach * 2;
        this.cache = new byte[(reachX2 * reachX2 * reachX2) / 4];
        this.written = new int[cache.length / 16];
    }

    @Override
    public void resetCache() {
        if (writtenCount > written.length) Arrays.fill(cache, (byte) 0);
        else for (int i = 0; i < writtenCount; i++) cache[written[i]] = 0;
        writtenCount = 0;
    }

    private void write(int bit) {
        if (cache[entry] == 0 && writtenCount <= written.length) {
            if (writtenCount < written.length) written[writtenCount] = entry;
            writtenCount++;
        }
        cache[entry] |= bit;
    }

    @Override
    public void setVisible(int x, int y, int z) {
        positionKey = x + y * reachX2 + z * reachX2 * reachX2;
        entry = positionKey / 4;
        offset = (positionKey % 4) * 2;
        write(1 << offset);
    }

    @Override
    public void setHidden(int x, int y, int z) {
        positionKey = x + y * reachX2 + z * reachX2 * reachX2;
        entry = positionKey / 4;
        offset = (positionKey % 4) * 2;
        write(1 << offset + 1);
    }

    @Override
    public int getState(int x, int y, int z) {
        positionKey = x + y * reachX2 + z * reachX2 * reachX2;
        entry = positionKey / 4;
        offset = (positionKey % 4) * 2;
        return cache[entry] >> offset & 3;
    }

    @Override
    public void setLastVisible() {
        write(1 << offset);
    }

    @Override
    public void setLastHidden() {
        write(1 << offset + 1);
    }

}
