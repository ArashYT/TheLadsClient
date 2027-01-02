package com.thelads.core.perf.speed.gpub;

/** A set of driver handles that empties in one step: an entry only counts while its stamp is the current one. */
public final class HandleMarks {
    private long[] handles;
    private int[] stamps;
    private int stamp = 1;
    private int size;
    private long last;
    private boolean hasLast;

    public HandleMarks(int capacity) {
        int length = Integer.highestOneBit(Math.max(8, capacity) * 2 - 1);
        this.handles = new long[length];
        this.stamps = new int[length];
    }

    public void add(long handle) {
        if (this.hasLast && this.last == handle) return; // the same buffer is bound many times in a row
        int slot = this.slot(handle);
        if (this.stamps[slot] != this.stamp) {
            if ((this.size + 1) * 2 > this.handles.length) {
                this.grow();
                slot = this.slot(handle);
            }
            this.handles[slot] = handle;
            this.stamps[slot] = this.stamp;
            this.size++;
        }
        this.last = handle;
        this.hasLast = true;
    }

    public boolean contains(long handle) {
        return this.size != 0 && this.stamps[this.slot(handle)] == this.stamp;
    }

    public void clear() {
        if (this.size == 0) return;
        this.size = 0;
        this.hasLast = false;
        if (++this.stamp == 0) {
            java.util.Arrays.fill(this.stamps, 0);
            this.stamp = 1;
        }
    }

    public int size() {
        return this.size;
    }

    /** Where the handle is, or the free place where it belongs. At most half of the table is used, so there is one. */
    private int slot(long handle) {
        int mask = this.handles.length - 1;
        int slot = (int) ((handle * 0x9E3779B97F4A7C15L) >>> 32) & mask;
        while (this.stamps[slot] == this.stamp && this.handles[slot] != handle) slot = (slot + 1) & mask;
        return slot;
    }

    private void grow() {
        long[] oldHandles = this.handles;
        int[] oldStamps = this.stamps;
        this.handles = new long[oldHandles.length * 2];
        this.stamps = new int[oldHandles.length * 2];
        for (int i = 0; i < oldHandles.length; i++) {
            if (oldStamps[i] != this.stamp) continue;
            int slot = this.slot(oldHandles[i]);
            this.handles[slot] = oldHandles[i];
            this.stamps[slot] = this.stamp;
        }
    }
}
