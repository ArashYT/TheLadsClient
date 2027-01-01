package com.thelads.core.v26_2.speed.memb;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * Up to 256 neighbouring bitmap font letters in one byte array. A letter is: bytes per line, left edge, right edge,
 * then its 16 lines (only the used top bytes of each). Equal pages are equal objects, so two fonts can hold one.
 */
public final class GlyphPage {
    public static final int SIZE = 256, LINES = 16;
    private static final int HEADER = 3, ABSENT = 0xFFFF;

    private final char[] starts;
    private final byte[] data;

    private GlyphPage(char[] starts, byte[] data) {
        this.starts = starts;
        this.data = data;
    }

    public static final class Builder {
        private final char[] starts = new char[SIZE];
        private final ByteArrayOutputStream data = new ByteArrayOutputStream();

        public Builder() {
            Arrays.fill(starts, (char) ABSENT);
        }

        /** False when the letter cannot be kept without loss; the page is then unusable. {@code lines}: left-aligned, 16 of them. */
        public boolean add(int slot, int bitWidth, int left, int right, int[] lines) {
            if (bitWidth != 8 && bitWidth != 16 && bitWidth != 24 && bitWidth != 32) return false;
            if (left != (byte) left || right != (byte) right || lines.length != LINES) return false;
            int bytes = bitWidth / 8;
            int unused = bytes == 4 ? 0 : -1 >>> bitWidth;
            starts[slot] = (char) data.size();
            data.write(bytes);
            data.write(left);
            data.write(right);
            for (int line : lines) {
                if ((line & unused) != 0) return false;
                for (int b = 0; b < bytes; b++) data.write(line >>> (24 - 8 * b));
            }
            return true;
        }

        public boolean isEmpty() { return data.size() == 0; }

        public GlyphPage build() { return new GlyphPage(starts.clone(), data.toByteArray()); }
    }

    public boolean has(int slot) { return starts[slot] != ABSENT; }

    public int bitWidth(int slot) { return data[starts[slot]] * 8; }

    public int left(int slot) { return data[starts[slot] + 1]; }

    public int right(int slot) { return data[starts[slot] + 2]; }

    public int line(int slot, int index) {
        if (index < 0 || index >= LINES) throw new IndexOutOfBoundsException(index);
        int start = starts[slot], bytes = data[start];
        int at = start + HEADER + index * bytes, value = 0;
        for (int b = 0; b < bytes; b++) value |= (data[at + b] & 0xFF) << (24 - 8 * b);
        return value;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof GlyphPage page && Arrays.equals(starts, page.starts) && Arrays.equals(data, page.data);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(data) * 31 + Arrays.hashCode(starts);
    }
}
