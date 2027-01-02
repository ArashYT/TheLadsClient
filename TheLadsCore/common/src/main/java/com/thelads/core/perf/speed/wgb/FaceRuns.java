package com.thelads.core.perf.speed.wgb;

import java.util.BitSet;

/**
 * The outer faces of a filled grid, in the order the game lists them: runs along z, then along y, then along x; of each run
 * the face at its start, then the one at its end. Cell (x, y, z) is bit {@code (x * sizeY + y) * sizeZ + z}.
 */
public final class FaceRuns {
    /** Directions as {@code axis * 2}, plus 1 for the positive side; axes x, y, z are 0, 1, 2. */
    public interface Sink {
        void face(int direction, int x, int y, int z);
    }

    private FaceRuns() {}

    public static void walk(BitSet cells, int sizeX, int sizeY, int sizeZ, Sink sink) {
        if (cells.isEmpty()) return;
        for (int x = 0; x < sizeX; x++) {
            for (int y = 0; y < sizeY; y++) {
                int row = (x * sizeY + y) * sizeZ, end = row + sizeZ;
                int from = cells.nextSetBit(row);
                while (from >= 0 && from < end) {
                    int to = Math.min(cells.nextClearBit(from), end);
                    sink.face(4, x, y, from - row);
                    sink.face(5, x, y, to - 1 - row);
                    from = to < end ? cells.nextSetBit(to) : -1;
                }
            }
        }
        for (int z = 0; z < sizeZ; z++) {
            for (int x = 0; x < sizeX; x++) {
                boolean inside = false;
                for (int y = 0, i = x * sizeY * sizeZ + z; y < sizeY; y++, i += sizeZ) {
                    boolean full = cells.get(i);
                    if (full != inside) sink.face(full ? 2 : 3, x, full ? y : y - 1, z);
                    inside = full;
                }
                if (inside) sink.face(3, x, sizeY - 1, z);
            }
        }
        int plane = sizeY * sizeZ;
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                boolean inside = false;
                for (int x = 0, i = y * sizeZ + z; x < sizeX; x++, i += plane) {
                    boolean full = cells.get(i);
                    if (full != inside) sink.face(full ? 0 : 1, full ? x : x - 1, y, z);
                    inside = full;
                }
                if (inside) sink.face(1, sizeX - 1, y, z);
            }
        }
    }
}
