package com.thelads.core.perf.speed.frame;

/** Which cell of a repeating picture comes after this one, guessed from the last steps. Starts with +x, the way clouds drift. */
public final class CellSteps {
    /** A longer way than this is a jump (teleport, other world) and says nothing about the direction. */
    private static final int FAR = 3;

    private int x, z, width, height;
    private int stepX = 1, stepZ = 1;

    /** Now in cell ({@code x}, {@code z}) of a picture with that many cells, after which it starts over. */
    public void at(int x, int z, int width, int height) {
        if (width == this.width && height == this.height) {
            int dx = way(this.x, x, width), dz = way(this.z, z, height);
            if (Math.abs(dx) <= FAR && Math.abs(dz) <= FAR) {
                if (dx != 0) stepX = Integer.signum(dx);
                if (dz != 0) stepZ = Integer.signum(dz);
            }
        }
        this.x = x;
        this.z = z;
        this.width = width;
        this.height = height;
    }

    public int nextX() { return Math.floorMod(x + stepX, width); }

    public int nextZ() { return Math.floorMod(z + stepZ, height); }

    /** The shorter way around from one cell to another. */
    static int way(int from, int to, int size) {
        int forward = Math.floorMod(to - from, size);
        return forward > size / 2 ? forward - size : forward;
    }
}
