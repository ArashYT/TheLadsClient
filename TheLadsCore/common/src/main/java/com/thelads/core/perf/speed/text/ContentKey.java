package com.thelads.core.perf.speed.text;

import java.util.Arrays;

/**
 * Everything a kept text depends on, written out as numbers and objects. One instance is filled again and again to look
 * things up; only a {@link #copy()} may be stored. Not thread-safe.
 */
public final class ContentKey {
    private final int[] numbers;
    private final Object[] items;
    private int numberCount, itemCount, hash;

    public ContentKey(int maxNumbers, int maxItems) {
        this(new int[maxNumbers], new Object[maxItems]);
    }

    private ContentKey(int[] numbers, Object[] items) {
        this.numbers = numbers;
        this.items = items;
    }

    public void clear() {
        Arrays.fill(items, 0, itemCount, null);
        numberCount = itemCount = hash = 0;
    }

    /** @return false when full; the key is then incomplete and must not be used */
    public boolean number(int value) {
        if (numberCount == numbers.length) return false;
        numbers[numberCount++] = value;
        hash = hash * 31 + value;
        return true;
    }

    /**
     * @param itemHash equal items must have equal hashes; it may be cheaper and weaker than {@code hashCode()}
     * @return false when full; the key is then incomplete and must not be used
     */
    public boolean item(Object item, int itemHash) {
        if (itemCount == items.length) return false;
        items[itemCount++] = item;
        hash = hash * 31 + itemHash;
        return true;
    }

    public int numbers() { return numberCount; }
    public int numberAt(int index) { return numbers[index]; }
    public int items() { return itemCount; }
    public Object itemAt(int index) { return items[index]; }

    /** A trimmed copy that is never filled again. */
    public ContentKey copy() {
        ContentKey copy = new ContentKey(Arrays.copyOf(numbers, numberCount), Arrays.copyOf(items, itemCount));
        copy.numberCount = numberCount;
        copy.itemCount = itemCount;
        copy.hash = hash;
        return copy;
    }

    @Override
    public int hashCode() { return hash; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof ContentKey key) || hash != key.hash || itemCount != key.itemCount
                || !Arrays.equals(numbers, 0, numberCount, key.numbers, 0, key.numberCount)) return false;
        for (int i = 0; i < itemCount; i++) {
            Object a = items[i], b = key.items[i];
            if (!java.util.Objects.equals(a, b)) return false;
        }
        return true;
    }
}
