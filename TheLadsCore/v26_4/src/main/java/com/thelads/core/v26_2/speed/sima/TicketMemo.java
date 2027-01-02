package com.thelads.core.v26_2.speed.sima;

/**
 * Remembers which load tickets were added since tickets were last removed or aged. Adding one of them again changes
 * nothing. One thread only. Two tickets in the same slot push each other out, which costs a normal add and no more.
 */
public final class TicketMemo {
    private static final int SLOTS = 256;

    private final long[] chunks = new long[SLOTS];
    private final int[] levels = new int[SLOTS];
    /** The removal count at the time of the add, plus one: 0 is an empty slot. */
    private final long[] stamps = new long[SLOTS];

    public boolean has(long chunk, int level, long removals) {
        int slot = slot(chunk, level);
        return stamps[slot] == removals + 1L && chunks[slot] == chunk && levels[slot] == level;
    }

    public void added(long chunk, int level, long removals) {
        int slot = slot(chunk, level);
        chunks[slot] = chunk;
        levels[slot] = level;
        stamps[slot] = removals + 1L;
    }

    private static int slot(long chunk, int level) {
        long mixed = (chunk + level * 31L) * 0x9E3779B97F4A7C15L;
        return (int) (mixed >>> 56);
    }
}
