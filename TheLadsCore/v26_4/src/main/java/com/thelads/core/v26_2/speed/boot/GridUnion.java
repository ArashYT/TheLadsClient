package com.thelads.core.v26_2.speed.boot;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.boot.mixin.BitGridAccess;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.IndexMerger;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. Joining two shapes asks about every small cell one by one; the cells are
 * bits already, so a union can be made a row at a time ({@link RowUnion}). Everything unusual is left to the game.
 */
public final class GridUnion {
    private static final int CHECKS = 64;
    private static final AtomicInteger CHECKED = new AtomicInteger();

    private GridUnion() {}

    /** The union, or null when the game has to make it. */
    public static BitSetDiscreteVoxelShape join(DiscreteVoxelShape first, DiscreteVoxelShape second, IndexMerger x, IndexMerger y, IndexMerger z) {
        try {
            if (first.getClass() != BitSetDiscreteVoxelShape.class || second.getClass() != BitSetDiscreteVoxelShape.class) return null;
            if (first.getZSize() > RowUnion.MAX_ROW || second.getZSize() > RowUnion.MAX_ROW) return null;
            int xs = x.size() - 1, ys = y.size() - 1, zs = z.size() - 1;
            if (!fits(xs) || !fits(ys) || !fits(zs)) return null;
            int[][] xi = indexes(x, xs), yi = indexes(y, ys), zi = indexes(z, zs);
            if (xi == null || yi == null || zi == null) return null;
            RowUnion union = RowUnion.of(grid(first), xi[0], yi[0], zi[0], grid(second), xi[1], yi[1], zi[1]);
            BitSetDiscreteVoxelShape shape = new BitSetDiscreteVoxelShape(xs, ys, zs);
            BitGridAccess out = (BitGridAccess) (Object) shape;
            out.lads$speed$boot$storage().or(union.cells);
            out.lads$speed$boot$xMin(union.xMin);
            out.lads$speed$boot$yMin(union.yMin);
            out.lads$speed$boot$zMin(union.zMin);
            out.lads$speed$boot$xMax(union.xMax);
            out.lads$speed$boot$yMax(union.yMax);
            out.lads$speed$boot$zMax(union.zMax);
            return shape;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.BOOT_GRID_UNION, t);
            return null;
        }
    }

    public static boolean check() {
        return CHECKED.get() < CHECKS && CHECKED.incrementAndGet() <= CHECKS;
    }

    public static boolean same(BitSetDiscreteVoxelShape a, BitSetDiscreteVoxelShape b) {
        for (Direction.Axis axis : Direction.Axis.values()) {
            if (a.getSize(axis) != b.getSize(axis) || a.firstFull(axis) != b.firstFull(axis) || a.lastFull(axis) != b.lastFull(axis)) return false;
        }
        return ((BitGridAccess) (Object) a).lads$speed$boot$storage().equals(((BitGridAccess) (Object) b).lads$speed$boot$storage());
    }

    private static boolean fits(int size) { return size >= 1 && size <= RowUnion.MAX_ROW; }

    private static RowUnion.Grid grid(DiscreteVoxelShape shape) {
        return new RowUnion.Grid(((BitGridAccess) (Object) shape).lads$speed$boot$storage(), shape.getXSize(), shape.getYSize(), shape.getZSize());
    }

    /** Which cell of the first and of the second shape each of the {@code size} cells comes from; null if the merger is unusual. */
    private static int[][] indexes(IndexMerger merger, int size) {
        int[] first = new int[size], second = new int[size], count = new int[1];
        boolean whole = merger.forMergedIndexes((a, b, at) -> {
            if (at != count[0] || at >= size) return false;
            first[at] = a;
            second[at] = b;
            count[0]++;
            return true;
        });
        return whole && count[0] == size ? new int[][] {first, second} : null;
    }
}
