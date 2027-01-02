package com.thelads.core.v26_2.speed.light;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.function.LongConsumer;
import net.minecraft.core.SectionPos;

/** Which of the 27 sections around a light change can see it, as bits: {@code (dx + 1) * 9 + (dy + 1) * 3 + dz + 1}. */
final class LightMarks {
    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    /** By block index {@code y << 8 | z << 4 | x}: the sections of the blocks around it, as SectionPos.aroundAndAtBlockPos. */
    private static final int[] AROUND = new int[4096];

    static {
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, z = i >> 4 & 15, y = i >> 8;
            for (int dx = x == 0 ? -1 : 0; dx <= (x == 15 ? 1 : 0); dx++) {
                for (int dy = y == 0 ? -1 : 0; dy <= (y == 15 ? 1 : 0); dy++) {
                    for (int dz = z == 0 ? -1 : 0; dz <= (z == 15 ? 1 : 0); dz++) AROUND[i] |= 1 << (dx + 1) * 9 + (dy + 1) * 3 + dz + 1;
                }
            }
        }
    }

    private LightMarks() {}

    static int around(int index) {
        return AROUND[index];
    }

    /** The marks of every block whose light differs between the two layers, compared a row of 16 at a time. */
    static int changed(byte[] before, byte[] after) {
        int marks = 0;
        for (int row = 0; row < 256; row++) {
            long difference = (long) LONGS.get(before, row << 3) ^ (long) LONGS.get(after, row << 3);
            if (difference == 0) continue;
            marks |= AROUND[row << 4 | 7]; // also right when only an end differs: its marks include these
            if ((difference & 15L) != 0) marks |= AROUND[row << 4];
            if (difference >>> 60 != 0) marks |= AROUND[row << 4 | 15];
        }
        return marks;
    }

    static void forEach(long section, int marks, LongConsumer out) {
        int x = SectionPos.x(section), y = SectionPos.y(section), z = SectionPos.z(section);
        for (int left = marks; left != 0; left &= left - 1) {
            int bit = Integer.numberOfTrailingZeros(left);
            out.accept(SectionPos.asLong(x + bit / 9 - 1, y + bit / 3 % 3 - 1, z + bit % 3 - 1));
        }
    }
}
