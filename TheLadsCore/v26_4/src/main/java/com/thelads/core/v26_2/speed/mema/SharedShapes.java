package com.thelads.core.v26_2.speed.mema;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.mema.mixin.BitSetGridAccessor;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.SliceShape;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * mem.shapes. Method by vancevoj (Antimatter), rebuilt for Lads. Blocks build their shapes one by one, so the same grids,
 * coordinate lists and side faces exist many times. Until startup ends each is kept once. Only the exact vanilla classes
 * take part (a subclass may carry more than what is compared), and shapes made during play are left alone.
 */
public final class SharedShapes {
    private static final InternTable<ShareKeys.Grid, DiscreteVoxelShape> GRIDS = new InternTable<>(100_000);
    private static final InternTable<ShareKeys.Coords, DoubleList> COORDS = new InternTable<>(100_000);
    private static final InternTable<ShareKeys.Slice, SliceShape> SLICES = new InternTable<>(100_000);
    private static final InternTable<ShareKeys.Elements, VoxelShape[]> FACES = new InternTable<>(100_000);
    private static final LoadWindow WINDOW = new LoadWindow(false, GRIDS, COORDS, SLICES, FACES);

    private SharedShapes() {}

    public static DiscreteVoxelShape grid(DiscreteVoxelShape grid) {
        if (!GRIDS.isOpen() || grid == null || grid.getClass() != BitSetDiscreteVoxelShape.class
            || !SpeedFeature.MEM_SHAPES.on()) return grid;
        try {
            BitSetGridAccessor in = (BitSetGridAccessor) (Object) grid;
            return GRIDS.share(new ShareKeys.Grid(grid.getXSize(), grid.getYSize(), grid.getZSize(),
                in.lads$speed$mema$xMin(), in.lads$speed$mema$yMin(), in.lads$speed$mema$zMin(),
                in.lads$speed$mema$xMax(), in.lads$speed$mema$yMax(), in.lads$speed$mema$zMax(),
                in.lads$speed$mema$storage()), grid);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_SHAPES, t);
            return grid;
        }
    }

    public static DoubleList coords(DoubleList coords) {
        if (!COORDS.isOpen() || coords == null || coords.getClass() != DoubleArrayList.class
            || !SpeedFeature.MEM_SHAPES.on()) return coords;
        try {
            return shareCoords(COORDS, (DoubleArrayList) coords);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_SHAPES, t);
            return coords;
        }
    }

    /** Merging shapes leaves lists over arrays that are too long; the copy that stays is cut to size. */
    static DoubleList shareCoords(InternTable<ShareKeys.Coords, DoubleList> table, DoubleArrayList coords) {
        double[] values = coords.elements();
        boolean exact = values.length == coords.size();
        if (!exact) values = Arrays.copyOf(values, coords.size());
        ShareKeys.Coords key = new ShareKeys.Coords(values);
        DoubleList known = table.find(key);
        return known != null ? known : table.share(key, exact ? coords : DoubleArrayList.wrap(values));
    }

    /** What a slice is known by, or null when it must not be shared. */
    private static ShareKeys.Slice sliceKey(VoxelShape of, DiscreteVoxelShape grid, Direction.Axis axis, int layer) {
        if (!SLICES.isOpen() || !SpeedFeature.MEM_SHAPES.on()) return null;
        if (of.getClass() != ArrayVoxelShape.class && of.getClass() != CubeVoxelShape.class) return null;
        if (grid.getClass() != BitSetDiscreteVoxelShape.class) return null;
        Direction.Axis first = axis == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
        Direction.Axis second = axis == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
        return new ShareKeys.Slice(grid, axis, layer, new ShareKeys.Coords(of.getCoords(first).toDoubleArray()),
            new ShareKeys.Coords(of.getCoords(second).toDoubleArray()));
    }

    /** {@code made} or an equal slice made before. A slice reads only its grid layer and its source's two other axes. */
    public static SliceShape slice(SliceShape made, VoxelShape of, DiscreteVoxelShape grid, Direction.Axis axis, int layer) {
        if (!SLICES.isOpen() || made == null || made.getClass() != SliceShape.class) return made;
        try {
            ShareKeys.Slice key = sliceKey(of, grid, axis, layer);
            return key == null ? made : SLICES.share(key, made);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_SHAPES, t);
            return made;
        }
    }

    public static VoxelShape[] faces(VoxelShape[] faces) {
        if (!FACES.isOpen() || faces == null || !SpeedFeature.MEM_SHAPES.on()) return faces;
        try {
            return FACES.share(new ShareKeys.Elements(faces), faces);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_SHAPES, t);
            return faces;
        }
    }

    public static void reloading(ReloadInstance reload) {
        try {
            WINDOW.follow(reload.done());
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_SHAPES, t);
        }
    }
}
