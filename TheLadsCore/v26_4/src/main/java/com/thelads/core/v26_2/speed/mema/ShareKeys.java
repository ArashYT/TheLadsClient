package com.thelads.core.v26_2.speed.mema;

import java.util.Arrays;
import java.util.BitSet;

/** What has to match, exactly, before two loaded objects may become one. */
final class ShareKeys {
    private ShareKeys() {}

    /** Coordinates, compared by their bits: 0.0 and -0.0 stay apart. */
    record Coords(double[] values) {
        @Override public boolean equals(Object o) {
            return o instanceof Coords other && Arrays.equals(values, other.values);
        }

        @Override public int hashCode() {
            return Arrays.hashCode(values);
        }
    }

    record Flags(boolean[] values) {
        @Override public boolean equals(Object o) {
            return o instanceof Flags other && Arrays.equals(values, other.values);
        }

        @Override public int hashCode() {
            return Arrays.hashCode(values);
        }
    }

    /** An array of the same kind holding the very same objects in the same order. */
    record Elements(Object[] values) {
        @Override public boolean equals(Object o) {
            if (!(o instanceof Elements other) || values.length != other.values.length
                || values.getClass() != other.values.getClass()) return false;
            for (int i = 0; i < values.length; i++) {
                if (values[i] != other.values[i]) return false;
            }
            return true;
        }

        @Override public int hashCode() {
            int hash = values.length;
            for (Object value : values) hash = 31 * hash + System.identityHashCode(value);
            return hash;
        }
    }

    /** A voxel grid: its size, the box around its filled voxels, and the voxels. */
    record Grid(int xSize, int ySize, int zSize, int xMin, int yMin, int zMin, int xMax, int yMax, int zMax, BitSet voxels) {}

    /** One layer of a grid (the same grid object) with the coordinates along the two other axes. */
    record Slice(Object grid, Object axis, int layer, Coords first, Coords second) {
        @Override public boolean equals(Object o) {
            return o instanceof Slice other && grid == other.grid && axis == other.axis && layer == other.layer
                && first.equals(other.first) && second.equals(other.second);
        }

        @Override public int hashCode() {
            int hash = 31 * System.identityHashCode(grid) + System.identityHashCode(axis);
            return 31 * (31 * (31 * hash + layer) + first.hashCode()) + second.hashCode();
        }
    }
}
