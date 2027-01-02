package com.thelads.core.perf.speed.wgb;

/**
 * Adds up how structures bend the ground around them, one structure part at a time and only over the cells that part reaches,
 * instead of asking every part at every cell. Parts must be added in the game's order: each cell then gets the same numbers
 * added in the same order, without the zeros in between.
 */
public final class BeardSum {
    /** Radius of the game's table: offsets -12 to 11 count, all others give 0. Burying gives 0 from a distance of 6 on. */
    private static final int REACH = 12;

    @FunctionalInterface
    public interface Bury {
        float at(float dx, float dy, float dz);
    }

    @FunctionalInterface
    public interface Beard {
        float at(int dx, int dy, int dz, int toGround);
    }

    private final float[] out;
    private final int minX, minY, minZ, stepX, stepY, stepZ, strideX, strideY, strideZ;
    /** The cells the game fills, inclusive; everything outside stays 0. */
    private final int fromX, fromY, fromZ, toX, toY, toZ;
    private final Bury bury;
    private final Beard beard;
    // The cells of the part being added.
    private int x0, x1, y0, y1, z0, z1;

    /**
     * @param min the block of cell 0, {@code step} the blocks per cell, {@code stride} the array distance of two cells, each x, y, z
     * @param from first cell to fill, {@code to} last one, each x, y, z
     */
    public BeardSum(float[] out, int[] min, int[] step, int[] stride, int[] from, int[] to, Bury bury, Beard beard) {
        this.out = out;
        minX = min[0]; minY = min[1]; minZ = min[2];
        stepX = step[0]; stepY = step[1]; stepZ = step[2];
        strideX = stride[0]; strideY = stride[1]; strideZ = stride[2];
        fromX = from[0]; fromY = from[1]; fromZ = from[2];
        toX = to[0]; toY = to[1]; toZ = to[2];
        this.bury = bury;
        this.beard = beard;
    }

    /** Cells of blocks {@code lowX..highX} and so on; false when none of them is filled. */
    private boolean reach(int lowX, int lowY, int lowZ, int highX, int highY, int highZ) {
        x0 = Math.max(fromX, -Math.floorDiv(minX - lowX, stepX));
        y0 = Math.max(fromY, -Math.floorDiv(minY - lowY, stepY));
        z0 = Math.max(fromZ, -Math.floorDiv(minZ - lowZ, stepZ));
        x1 = Math.min(toX, Math.floorDiv(highX - minX, stepX));
        y1 = Math.min(toY, Math.floorDiv(highY - minY, stepY));
        z1 = Math.min(toZ, Math.floorDiv(highZ - minZ, stepZ));
        return x0 <= x1 && y0 <= y1 && z0 <= z1;
    }

    private static int outside(int at, int low, int high) {
        return Math.max(0, Math.max(low - at, at - high));
    }

    public void bury(int lowX, int lowZ, int highX, int highZ, int ground) {
        if (!reach(lowX - REACH, ground - REACH, lowZ - REACH, highX + REACH, ground + REACH, highZ + REACH)) return;
        for (int x = x0; x <= x1; x++) {
            int dx = outside(minX + x * stepX, lowX, highX);
            for (int z = z0; z <= z1; z++) {
                int dz = outside(minZ + z * stepZ, lowZ, highZ);
                int i = x * strideX + y0 * strideY + z * strideZ;
                for (int y = y0; y <= y1; y++, i += strideY) {
                    out[i] += bury.at(dx, (minY + y * stepY - ground) / 2.0F, dz);
                }
            }
        }
    }

    public void beardThin(int lowX, int lowZ, int highX, int highZ, int ground) {
        if (!reach(lowX - REACH, ground - REACH, lowZ - REACH, highX + REACH, ground + REACH, highZ + REACH)) return;
        for (int x = x0; x <= x1; x++) {
            int dx = outside(minX + x * stepX, lowX, highX);
            for (int z = z0; z <= z1; z++) {
                int dz = outside(minZ + z * stepZ, lowZ, highZ);
                int i = x * strideX + y0 * strideY + z * strideZ;
                for (int y = y0; y <= y1; y++, i += strideY) {
                    int up = minY + y * stepY - ground;
                    out[i] += beard.at(dx, up, dz, up) * 0.8F;
                }
            }
        }
    }

    public void beardBox(int lowX, int lowZ, int highX, int highY, int highZ, int ground) {
        if (!reach(lowX - REACH, Math.min(ground, highY) - REACH, lowZ - REACH,
                highX + REACH, Math.max(ground, highY) + REACH, highZ + REACH)) return;
        for (int x = x0; x <= x1; x++) {
            int dx = outside(minX + x * stepX, lowX, highX);
            for (int z = z0; z <= z1; z++) {
                int dz = outside(minZ + z * stepZ, lowZ, highZ);
                int i = x * strideX + y0 * strideY + z * strideZ;
                for (int y = y0; y <= y1; y++, i += strideY) {
                    int blockY = minY + y * stepY;
                    out[i] += beard.at(dx, outside(blockY, ground, highY), dz, blockY - ground) * 0.8F;
                }
            }
        }
    }

    public void encapsulate(int lowX, int lowY, int lowZ, int highX, int highY, int highZ) {
        if (!reach(lowX - REACH, lowY - REACH, lowZ - REACH, highX + REACH, highY + REACH, highZ + REACH)) return;
        for (int x = x0; x <= x1; x++) {
            int dx = outside(minX + x * stepX, lowX, highX);
            for (int z = z0; z <= z1; z++) {
                int dz = outside(minZ + z * stepZ, lowZ, highZ);
                int i = x * strideX + y0 * strideY + z * strideZ;
                for (int y = y0; y <= y1; y++, i += strideY) {
                    int dy = outside(minY + y * stepY, lowY, highY);
                    out[i] += bury.at(dx / 2.0F, dy / 2.0F, dz / 2.0F) * 0.8F;
                }
            }
        }
    }

    public void junction(int sourceX, int sourceY, int sourceZ) {
        if (!reach(sourceX - REACH, sourceY - REACH, sourceZ - REACH, sourceX + REACH, sourceY + REACH, sourceZ + REACH)) return;
        for (int x = x0; x <= x1; x++) {
            int dx = minX + x * stepX - sourceX;
            for (int z = z0; z <= z1; z++) {
                int dz = minZ + z * stepZ - sourceZ;
                int i = x * strideX + y0 * strideY + z * strideZ;
                for (int y = y0; y <= y1; y++, i += strideY) {
                    int dy = minY + y * stepY - sourceY;
                    out[i] += beard.at(dx, dy, dz, dy) * 0.4F;
                }
            }
        }
    }
}
