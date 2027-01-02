package com.thelads.core.perf.speed.simb;

/**
 * Steps from a cell to the nearest hole, nearest cells first, each cell once. The game walks every path instead;
 * the smallest step count is the same. Works on an 11 x 11 field around the fluid, which a walk of 1 + 4 steps cannot leave.
 * One object per thread.
 */
public final class SlopeSearch {
    public static final int SIZE = 11, CELLS = SIZE * SIZE, ORIGIN = 5 * SIZE + 5, MAX_STEPS = 4;
    public static final int NONE = 1000;

    public interface Field {
        /** True when fluid can go from one cell to its neighbour. */
        boolean passes(int from, int direction, int to);

        boolean hole(int cell);
    }

    private final int[] queue = new int[CELLS];
    private final int[] seen = new int[CELLS];
    private int run;

    /** Directions 0..3 = the cell changes by -z, +x, +z, -x. */
    public static int step(int cell, int direction) {
        return switch (direction) {
            case 0 -> cell - 1;
            case 1 -> cell + SIZE;
            case 2 -> cell + 1;
            default -> cell - SIZE;
        };
    }

    public static int x(int cell) { return cell / SIZE - 5; }

    public static int z(int cell) { return cell % SIZE - 5; }

    /**
     * @param direction the way from the origin to the first cell
     * @return steps needed (1..maxSteps), or {@link #NONE}
     */
    public int steps(Field field, int direction, int maxSteps) {
        if (maxSteps > MAX_STEPS) throw new IllegalArgumentException("too far: " + maxSteps);
        if (++run == 0) {
            java.util.Arrays.fill(seen, 0);
            run = 1;
        }
        int start = step(ORIGIN, direction);
        int back = direction ^ 2;
        int head = 0, tail = 0;
        queue[tail++] = start;
        seen[start] = run;
        for (int pass = 1; pass <= maxSteps && head < tail; pass++) {
            for (int end = tail; head < end; head++) {
                int cell = queue[head];
                for (int way = 0; way < 4; way++) {
                    if (pass == 1 && way == back) continue;
                    int to = step(cell, way);
                    if (seen[to] == run || !field.passes(cell, way, to)) continue;
                    if (field.hole(to)) return pass;
                    seen[to] = run;
                    if (pass < maxSteps) queue[tail++] = to;
                }
            }
        }
        return NONE;
    }
}
