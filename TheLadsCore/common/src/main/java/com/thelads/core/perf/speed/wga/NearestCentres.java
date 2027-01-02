package com.thelads.core.perf.speed.wga;

/**
 * The four water-pocket centres nearest to a block, out of the twelve around it (2 x 3 x 2 grid cells). Walking a column only
 * the height changes, so the twelve are looked up once per twelve-high row and the sideways part of each distance is kept.
 *
 * <p>A key is {@code distance² * 16 + (15 - n)}, n being the centre's place in the game's own loop. The game lets a later
 * centre win a tie, so the smaller key is always the one the game puts first. Keys of different centres are never equal.
 */
public final class NearestCentres {
    public static final int CENTRES = 12;
    public static final int ROW = 12;

    private static final int ORDER_BITS = 4;
    private static final int LAST = (1 << ORDER_BITS) - 1;

    private final int[] slots = new int[CENTRES];
    private final int[] heights = new int[CENTRES];
    private final int[] near = new int[CENTRES];
    private int filled;
    private int x, z, rowStart;
    private int lookedY;

    private int first, second, third, fourth;

    /** Whether the twelve centres in here are the ones for this block. */
    public boolean holds(int blockX, int blockY, int blockZ) {
        int up = blockY + 1 - rowStart;
        return up >= 0 && up < ROW && x == blockX && z == blockZ && filled == CENTRES;
    }

    /** Starts over for a block column and the row that begins at {@code rowStart}; then twelve {@link #add} calls in loop order. */
    public void start(int blockX, int blockZ, int rowStart) {
        filled = 0;
        x = blockX;
        z = blockZ;
        this.rowStart = rowStart;
    }

    public void add(int slot, int centreX, int centreY, int centreZ) {
        int n = filled;
        int dx = centreX - x;
        int dz = centreZ - z;
        slots[n] = slot;
        heights[n] = centreY;
        near[n] = (dx * dx + dz * dz << ORDER_BITS) | (LAST - n);
        filled = n + 1;
    }

    private int key(int n, int blockY) {
        int dy = heights[n] - blockY;
        return near[n] + (dy * dy << ORDER_BITS);
    }

    /** Finds the nearest two; {@link #findRest} may follow for the other two. */
    public void findTwo(int blockY) {
        int a = Integer.MAX_VALUE;
        int b = Integer.MAX_VALUE;
        for (int n = 0; n < CENTRES; n++) {
            int k = key(n, blockY);
            if (k < a) {
                b = a;
                a = k;
            } else if (k < b) {
                b = k;
            }
        }
        first = a;
        second = b;
        lookedY = blockY;
    }

    public void findRest() {
        int c = Integer.MAX_VALUE;
        int d = Integer.MAX_VALUE;
        for (int n = 0; n < CENTRES; n++) {
            int k = key(n, lookedY);
            if (k <= second) continue;
            if (k < c) {
                d = c;
                c = k;
            } else if (k < d) {
                d = k;
            }
        }
        third = c;
        fourth = d;
    }

    private static int distance(int key) { return key >> ORDER_BITS; }

    private int slot(int key) { return slots[LAST - (key & LAST)]; }

    public int distance1() { return distance(first); }
    public int distance2() { return distance(second); }
    public int distance3() { return distance(third); }
    public int distance4() { return distance(fourth); }
    public int slot1() { return slot(first); }
    public int slot2() { return slot(second); }
    public int slot3() { return slot(third); }
    public int slot4() { return slot(fourth); }
}
