package com.thelads.core.v26_2.speed.wgb;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.wgb.FaceRuns;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;

/** Lists the outer faces of a shape straight from its bits. Tree leaves are spread with this. */
public final class ShapeFaces {
    private static final int CHECK_EVERY = 256;
    private static final Direction[] DIRECTIONS = new Direction[6];
    /** Only picks which calls are checked, so a lost count between threads does no harm. */
    private static int calls;

    static {
        for (Direction.Axis axis : Direction.Axis.values()) {
            int first = axis.choose(0, 2, 4);
            DIRECTIONS[first] = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE);
            DIRECTIONS[first + 1] = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        }
    }

    private ShapeFaces() {}

    public static boolean on() {
        return SpeedFeature.WORLDGEN_REGION.on() && Shape.OURS;
    }

    /** {@code vanilla} lists the faces the game's way. */
    public static void list(BitSet cells, int sizeX, int sizeY, int sizeZ, DiscreteVoxelShape.IntFaceConsumer consumer,
            Consumer<DiscreteVoxelShape.IntFaceConsumer> vanilla) {
        if (calls++ % CHECK_EVERY == 0) {
            List<Face> expected = new ArrayList<>();
            vanilla.accept((direction, x, y, z) -> expected.add(new Face(direction, x, y, z)));
            try {
                List<Face> ours = new ArrayList<>(expected.size());
                FaceRuns.walk(cells, sizeX, sizeY, sizeZ, (direction, x, y, z) -> ours.add(new Face(DIRECTIONS[direction], x, y, z)));
                if (!ours.equals(expected)) throw new IllegalStateException("shape faces differ from the game's");
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.WORLDGEN_REGION, t);
            }
            for (Face face : expected) consumer.consume(face.direction, face.x, face.y, face.z);
            return;
        }
        FaceRuns.walk(cells, sizeX, sizeY, sizeZ, (direction, x, y, z) -> consumer.consume(DIRECTIONS[direction], x, y, z));
    }

    private record Face(Direction direction, int x, int y, int z) {}

    private static final class Shape {
        static final boolean OURS = !OtherMods.change(DiscreteVoxelShape.class) && !OtherMods.change(BitSetDiscreteVoxelShape.class);
    }
}
