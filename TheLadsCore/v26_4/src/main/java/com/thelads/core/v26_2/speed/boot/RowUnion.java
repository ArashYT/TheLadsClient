package com.thelads.core.v26_2.speed.boot;

import java.util.BitSet;

/**
 * The union of two voxel grids that are stretched onto a common grid, a whole z row at a time. Free of Minecraft classes.
 * A grid is a bit set with the cell (x, y, z) at {@code (x * ySize + y) * zSize + z}. For every cell of the result an index
 * list per axis names the source cell; an index outside the source means empty.
 */
public final class RowUnion {
    /** Longest z row: it has to fit into a long. */
    public static final int MAX_ROW = 64;

    /** A source grid. */
    public record Grid(BitSet cells, int xSize, int ySize, int zSize) {}

    public final BitSet cells;
    /** Bounds as the game keeps them: first full cell, and last full cell + 1. */
    public final int xMin, yMin, zMin, xMax, yMax, zMax;

    private RowUnion(BitSet cells, int xMin, int yMin, int zMin, int xMax, int yMax, int zMax) {
        this.cells = cells;
        this.xMin = xMin;
        this.yMin = yMin;
        this.zMin = zMin;
        this.xMax = xMax;
        this.yMax = yMax;
        this.zMax = zMax;
    }

    public static RowUnion of(Grid a, int[] ax, int[] ay, int[] az, Grid b, int[] bx, int[] by, int[] bz) {
        int xs = ax.length, ys = ay.length, zs = az.length;
        long[] rowsA = rows(a, az), rowsB = rows(b, bz);
        long[] words = new long[(xs * ys * zs + 63) / 64];
        int xMin = Integer.MAX_VALUE, yMin = Integer.MAX_VALUE, xMax = Integer.MIN_VALUE, yMax = Integer.MIN_VALUE;
        long anyZ = 0;
        for (int x = 0; x < xs; x++) {
            for (int y = 0; y < ys; y++) {
                long row = row(a, rowsA, ax[x], ay[y]) | row(b, rowsB, bx[x], by[y]);
                if (row == 0) continue;
                int at = (x * ys + y) * zs, word = at >> 6, shift = at & 63;
                words[word] |= row << shift;
                if (shift + zs > 64) words[word + 1] |= row >>> 64 - shift;
                anyZ |= row;
                xMin = Math.min(xMin, x);
                xMax = x;
                yMin = Math.min(yMin, y);
                yMax = Math.max(yMax, y);
            }
        }
        boolean empty = anyZ == 0;
        int zMin = empty ? Integer.MAX_VALUE : Long.numberOfTrailingZeros(anyZ);
        int zMax = empty ? Integer.MIN_VALUE : 63 - Long.numberOfLeadingZeros(anyZ);
        // the game adds 1 to the "nothing found" value as well
        return new RowUnion(BitSet.valueOf(words), xMin, yMin, zMin, xMax + 1, yMax + 1, zMax + 1);
    }

    private static long row(Grid g, long[] rows, int x, int y) {
        return x < 0 || y < 0 || x >= g.xSize || y >= g.ySize ? 0 : rows[x * g.ySize + y];
    }

    /** Every z row of the source, already stretched onto the result's z axis. */
    private static long[] rows(Grid g, int[] zOf) {
        long[] out = new long[g.xSize * g.ySize];
        for (int i = 0; i < out.length; i++) {
            int start = i * g.zSize, end = start + g.zSize;
            long source = 0;
            for (int bit = g.cells.nextSetBit(start); bit >= 0 && bit < end; bit = g.cells.nextSetBit(bit + 1)) source |= 1L << bit - start;
            if (source == 0) continue;
            long row = 0;
            for (int z = 0; z < zOf.length; z++) {
                int from = zOf[z];
                if (from >= 0 && from < g.zSize && (source >>> from & 1) != 0) row |= 1L << z;
            }
            out[i] = row;
        }
        return out;
    }
}
