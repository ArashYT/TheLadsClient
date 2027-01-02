package com.thelads.core.perf.speed.wga;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LayeredBoxesTest {
    private static final long[][] HEIGHTS = {{0, 0}, {20, 90}, {100, 100}, {110, 110}};

    private static long distance(long[] box, long[] at) {
        long sum = 0;
        for (int i = 0; i < 7; i++) {
            long above = at[i] - box[i * 2 + 1] + 1;
            long off = above > 0 ? above : Math.max(box[i * 2] - at[i], 0);
            sum += off * off;
        }
        return sum;
    }

    private static List<long[]> boxes(Random random, int count) {
        List<long[]> boxes = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            long[] box = new long[14];
            for (int i = 0; i < 7; i++) {
                // Small numbers, so that equal distances are common.
                box[i * 2] = random.nextInt(40) - 20;
                box[i * 2 + 1] = box[i * 2] + random.nextInt(12);
            }
            long[] height = HEIGHTS[random.nextInt(HEIGHTS.length)];
            box[LayeredBoxes.HEIGHT * 2] = height[0];
            box[LayeredBoxes.HEIGHT * 2 + 1] = height[1];
            box[12] = box[13] = random.nextInt(3);
            boxes.add(box);
        }
        return boxes;
    }

    private static void add(LayeredBoxes.Builder builder, List<long[]> boxes) {
        if (boxes.size() == 1) {
            builder.leaf(boxes.get(0));
            return;
        }
        long[] around = boxes.get(0).clone();
        for (long[] box : boxes) {
            for (int i = 0; i < 14; i += 2) {
                around[i] = Math.min(around[i], box[i]);
                around[i + 1] = Math.max(around[i + 1], box[i + 1]);
            }
        }
        int node = builder.open(around);
        int part = Math.max(1, boxes.size() / 5);
        for (int from = 0; from < boxes.size(); from += part) {
            add(builder, boxes.subList(from, Math.min(boxes.size(), from + part)));
        }
        builder.close(node);
    }

    @Test
    void findsTheFirstOfTheNearest() {
        for (int seed = 0; seed < 30; seed++) {
            Random random = new Random(seed);
            List<long[]> boxes = boxes(random, 1 + random.nextInt(400));
            LayeredBoxes.Builder builder = new LayeredBoxes.Builder();
            add(builder, boxes);
            LayeredBoxes tree = builder.build();
            assertNotNull(tree);
            assertEquals(boxes.size(), tree.leaves());
            LayeredBoxes.Column column = tree.new Column();
            for (int n = 0; n < 60; n++) {
                long[] at = new long[7];
                for (int i = 0; i < 6; i++) at[i] = random.nextInt(50) - 25;
                column.start(at[0], at[1], at[2], at[3], at[5]);
                for (int height = -5; height < 120; height += 3) {
                    at[4] = height;
                    int first = 0;
                    for (int i = 1; i < boxes.size(); i++) {
                        if (distance(boxes.get(i), at) < distance(boxes.get(first), at)) first = i;
                    }
                    assertEquals(first, column.pick(height));
                    assertEquals(distance(boxes.get(first), at), column.pickedDistance());
                    int other = random.nextInt(boxes.size());
                    assertEquals(distance(boxes.get(other), at), column.distanceTo(other, height));
                }
            }
        }
    }

    @Test
    void refusesWhatItCannotHold() {
        assertNull(new LayeredBoxes.Builder().build());

        LayeredBoxes.Builder huge = new LayeredBoxes.Builder();
        long[] box = new long[14];
        box[1] = LayeredBoxes.LIMIT + 1;
        huge.leaf(box);
        assertNull(huge.build());

        LayeredBoxes.Builder layers = new LayeredBoxes.Builder();
        long[] around = new long[14];
        around[9] = 40;
        int node = layers.open(around);
        for (int i = 0; i < 32; i++) {
            long[] leaf = new long[14];
            leaf[8] = leaf[9] = i;
            layers.leaf(leaf);
        }
        layers.close(node);
        assertNull(layers.build());
    }
}
