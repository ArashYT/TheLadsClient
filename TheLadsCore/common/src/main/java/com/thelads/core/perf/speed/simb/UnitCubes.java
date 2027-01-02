package com.thelads.core.perf.speed.simb;

import java.util.Arrays;

/**
 * Stops a moving box at full blocks, with the same sums in the same order as the game's shape code, so every bit of
 * the result is the same. One object per thread.
 */
public final class UnitCubes {
    private static final double EPS = 1.0E-7;

    private int[] at = new int[3 * 16];
    private int count;
    private final double[] min = new double[3], max = new double[3];

    /** The movement that is left, after {@link #stop}. */
    public final double[] left = new double[3];

    public void clear() { count = 0; }

    public int count() { return count; }

    public int get(int cube, int axis) { return at[cube * 3 + axis]; }

    public void add(int x, int y, int z) {
        int i = count * 3;
        if (i == at.length) at = Arrays.copyOf(at, i * 2);
        at[i] = x;
        at[i + 1] = y;
        at[i + 2] = z;
        count++;
    }

    public void stop(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
            double moveX, double moveY, double moveZ) {
        left[0] = left[1] = left[2] = 0.0;
        boolean zFirst = Math.abs(moveX) < Math.abs(moveZ);
        for (int turn = 0; turn < 3; turn++) {
            int axis = turn == 0 ? 1 : (turn == 1) == zFirst ? 2 : 0;
            double move = axis == 0 ? moveX : axis == 1 ? moveY : moveZ;
            if (move == 0.0) continue;
            min[0] = minX + left[0];
            min[1] = minY + left[1];
            min[2] = minZ + left[2];
            max[0] = maxX + left[0];
            max[1] = maxY + left[1];
            max[2] = maxZ + left[2];
            left[axis] = along(axis, move);
        }
    }

    private double along(int a, double move) {
        int b = a == 2 ? 0 : a + 1, c = a == 0 ? 2 : a - 1;
        double lowB = min[b] + EPS, highB = max[b] - EPS, lowC = min[c] + EPS, highC = max[c] - EPS;
        double lowA = min[a] + EPS, highA = max[a] - EPS;
        for (int i = 0, end = count * 3; i < end; i += 3) {
            if (Math.abs(move) < EPS) return 0.0;
            double cubeB = at[i + b], cubeC = at[i + c];
            if (!(lowB < cubeB + 1.0 && highB >= cubeB && lowC < cubeC + 1.0 && highC >= cubeC)) continue;
            double cubeA = at[i + a];
            if (move > 0.0) {
                if (highA < cubeA) {
                    double gap = cubeA - max[a];
                    if (gap >= -EPS) move = Math.min(move, gap);
                }
            } else if (lowA >= cubeA + 1.0) {
                double gap = cubeA + 1.0 - min[a];
                if (gap <= EPS) move = Math.max(move, gap);
            }
        }
        return move;
    }
}
