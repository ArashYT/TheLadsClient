package com.thelads.core.perf.speed.simb;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class UnitCubesTest {
    private static final double EPS = 1.0E-7;

    /** Number of grid lines at or below the spot, minus one: how a shape finds its cell. */
    private static int index(int cube, double spot) {
        return spot < cube ? -1 : spot < cube + 1.0 ? 0 : 1;
    }

    /** The general shape walk for a shape with one cell. */
    private static double shape(int[] cube, int a, double[] min, double[] max, double distance) {
        if (Math.abs(distance) < EPS) return 0.0;
        int b = (a + 1) % 3, c = (a + 2) % 3;
        int aMin = index(cube[a], min[a] + EPS), aMax = index(cube[a], max[a] - EPS);
        int bMin = Math.max(0, index(cube[b], min[b] + EPS)), bMax = Math.min(1, index(cube[b], max[b] - EPS) + 1);
        int cMin = Math.max(0, index(cube[c], min[c] + EPS)), cMax = Math.min(1, index(cube[c], max[c] - EPS) + 1);
        if (bMin >= bMax || cMin >= cMax) return distance;
        if (distance > 0.0) {
            if (aMax + 1 < 1) {
                double gap = cube[a] - max[a];
                if (gap >= -EPS) distance = Math.min(distance, gap);
            }
        } else if (aMin - 1 >= 0) {
            double gap = cube[a] + 1.0 - min[a];
            if (gap <= EPS) distance = Math.max(distance, gap);
        }
        return distance;
    }

    private static double[] reference(List<int[]> cubes, double[] min, double[] max, double[] move) {
        double[] done = {0.0, 0.0, 0.0};
        int[] order = Math.abs(move[0]) < Math.abs(move[2]) ? new int[] {1, 2, 0} : new int[] {1, 0, 2};
        for (int axis : order) {
            if (move[axis] == 0.0) continue;
            double[] low = new double[3], high = new double[3];
            for (int i = 0; i < 3; i++) {
                low[i] = min[i] + done[i];
                high[i] = max[i] + done[i];
            }
            double distance = move[axis];
            for (int[] cube : cubes) {
                if (Math.abs(distance) < EPS) {
                    distance = 0.0;
                    break;
                }
                distance = shape(cube, axis, low, high, distance);
            }
            done[axis] = distance;
        }
        return done;
    }

    private static double spot(Random random) {
        double whole = random.nextInt(5) - 2;
        return switch (random.nextInt(5)) {
            case 0 -> whole;
            case 1 -> whole + (random.nextInt(5) - 2) * 5.0E-8;
            case 2 -> whole + 0.5;
            default -> whole + random.nextDouble();
        };
    }

    private static double move(Random random) {
        return switch (random.nextInt(6)) {
            case 0 -> 0.0;
            case 1 -> -0.0;
            case 2 -> (random.nextDouble() - 0.5) * 3.0E-7;
            case 3 -> -0.0784000015258789;
            default -> (random.nextDouble() - 0.5) * 4.0;
        };
    }

    @Test
    void everyBitLikeTheGeneralWalk() {
        Random random = new Random(11);
        UnitCubes fast = new UnitCubes();
        for (int round = 0; round < 300_000; round++) {
            List<int[]> cubes = new ArrayList<>();
            fast.clear();
            for (int i = random.nextInt(25); i >= 0; i--) {
                int[] cube = {random.nextInt(7) - 3, random.nextInt(7) - 3, random.nextInt(7) - 3};
                cubes.add(cube);
                fast.add(cube[0], cube[1], cube[2]);
            }
            double width = random.nextBoolean() ? 0.6F : random.nextDouble() * 2, height = random.nextBoolean() ? 1.8F : random.nextDouble() * 3;
            double[] min = {spot(random), spot(random), spot(random)};
            double[] max = {min[0] + width, min[1] + height, min[2] + width};
            double[] move = {move(random), move(random), move(random)};
            double[] wanted = reference(cubes, min, max, move);
            fast.stop(min[0], min[1], min[2], max[0], max[1], max[2], move[0], move[1], move[2]);
            for (int i = 0; i < 3; i++) {
                assertEquals(Double.doubleToRawLongBits(wanted[i]), Double.doubleToRawLongBits(fast.left[i]), "round " + round + " axis " + i);
            }
        }
    }
}
