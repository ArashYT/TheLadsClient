// OcclusionCulling by LogisticsCraft (MIT, commit 7a346ea), relocated by The Lads; see META-INF/lads-sources/entityculling/LICENSE.
package com.thelads.core.v1_20_1.embedded.entityculling.occlusion.cache;

import java.util.Arrays;

public class ArrayOcclusionCache implements OcclusionCache {

    private final int reachX2;
    private final byte[] cache;
    private int positionKey;
    private int entry;
    private int offset;
    // Lads: bounds of the entries written since the last reset; reset zeroes only those (every other entry is still 0).
    private int dirtyLo = Integer.MAX_VALUE;
    private int dirtyHi = -1;

    public ArrayOcclusionCache(int reach) {
        this.reachX2 = reach * 2;
        this.cache = new byte[(reachX2 * reachX2 * reachX2) / 4];
    }

    @Override
    public void resetCache() {
        if (dirtyHi >= dirtyLo) Arrays.fill(cache, dirtyLo, dirtyHi + 1, (byte) 0);
        dirtyLo = Integer.MAX_VALUE;
        dirtyHi = -1;
    }

    private void dirty() {
        if (entry < dirtyLo) dirtyLo = entry;
        if (entry > dirtyHi) dirtyHi = entry;
    }

    @Override
    public void setVisible(int x, int y, int z) {
        positionKey = x + y * reachX2 + z * reachX2 * reachX2;
        entry = positionKey / 4;
        offset = (positionKey % 4) * 2;
        cache[entry] |= 1 << offset;
        dirty();
    }

    @Override
    public void setHidden(int x, int y, int z) {
        positionKey = x + y * reachX2 + z * reachX2 * reachX2;
        entry = positionKey / 4;
        offset = (positionKey % 4) * 2;
        cache[entry] |= 1 << offset + 1;
        dirty();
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
        cache[entry] |= 1 << offset;
        dirty();
    }

    @Override
    public void setLastHidden() {
        cache[entry] |= 1 << offset + 1;
        dirty();
    }

}
