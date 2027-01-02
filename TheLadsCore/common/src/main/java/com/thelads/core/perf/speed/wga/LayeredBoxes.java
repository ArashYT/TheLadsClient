package com.thelads.core.perf.speed.wga;

import java.util.Arrays;

/**
 * A search tree of boxes in seven directions, kept as flat arrays in the order the tree is walked. One direction (the "height")
 * is set apart: boxes sharing the same height range form a layer. For a column of points that differ only in height, each layer
 * is searched once; the point itself is then a choice between a handful of layers.
 *
 * <p>Finds the same box as a walk over the tree that keeps the first of the nearest boxes. Distances are the game's climate
 * distances: the upper bound of a box already counts as one outside. Never changes after {@link Builder#build()}.
 */
public final class LayeredBoxes {
    public static final int AXES = 7;
    /** The direction set apart. */
    public static final int HEIGHT = 4;
    /** With numbers up to this size no distance can overflow: 7 * (2 * 2^28 + 1)^2 is below 2^63. */
    public static final long LIMIT = 1L << 28;
    private static final int MAX_LAYERS = 31;
    private static final int STRIDE = AXES * 2;

    /** min and max of each direction, per node. */
    private final long[] bounds;
    /** The node that follows once a node's whole branch is skipped. */
    private final int[] after;
    /** Number of the leaf, -1 for a branch. */
    private final int[] leafOf;
    /** The layers found below a node, one bit each. */
    private final int[] layersOf;
    private final int[] nodeOfLeaf;
    private final int nodes;
    private final long[] layerMin;
    private final long[] layerMax;
    private final int layers;

    private LayeredBoxes(Builder from, int[] layersOf, long[] layerMin, long[] layerMax, int layers) {
        this.nodes = from.nodes;
        this.bounds = Arrays.copyOf(from.bounds, nodes * STRIDE);
        this.after = Arrays.copyOf(from.after, nodes);
        this.leafOf = Arrays.copyOf(from.leafOf, nodes);
        this.nodeOfLeaf = Arrays.copyOf(from.nodeOfLeaf, from.leaves);
        this.layersOf = layersOf;
        this.layerMin = layerMin;
        this.layerMax = layerMax;
        this.layers = layers;
    }

    public int leaves() {
        return nodeOfLeaf.length;
    }

    public static boolean usual(long value) {
        return value >= -LIMIT && value <= LIMIT;
    }

    private static long square(long value) {
        return value * value;
    }

    private static long outside(long min, long max, long value) {
        long above = value - max + 1L;
        return above > 0L ? above : Math.max(min - value, 0L);
    }

    /** Squared distance without the height. */
    private long flatDistance(int node, long a, long b, long c, long d, long e, long f) {
        long[] box = bounds;
        int at = node * STRIDE;
        return square(outside(box[at], box[at + 1], a))
            + square(outside(box[at + 2], box[at + 3], b))
            + square(outside(box[at + 4], box[at + 5], c))
            + square(outside(box[at + 6], box[at + 7], d))
            + square(outside(box[at + 10], box[at + 11], e))
            + square(outside(box[at + 12], box[at + 13], f));
    }

    /** One column of points. Belongs to one thread. */
    public final class Column {
        private final long[] nearest = new long[layers];
        private final int[] winner = new int[layers];
        private long a, b, c, d, e;
        private boolean started;
        private long picked;

        /** Starts a column; the numbers are directions 0, 1, 2, 3 and 5 (6 is always asked at 0) and must be {@link #usual}. */
        public void start(long a, long b, long c, long d, long e) {
            if (started && a == this.a && b == this.b && c == this.c && d == this.d && e == this.e) return;
            this.a = a;
            this.b = b;
            this.c = c;
            this.d = d;
            this.e = e;
            for (int layer = 0; layer < layers; layer++) {
                // The winner of the column before is usually close: nothing farther away than it can win here.
                long best = started ? flatDistance(nodeOfLeaf[winner[layer]], a, b, c, d, e, 0L) + 1L : Long.MAX_VALUE;
                int found = -1;
                int bit = 1 << layer;
                for (int node = 0; node < nodes; ) {
                    if ((layersOf[node] & bit) == 0) {
                        node = after[node];
                        continue;
                    }
                    long distance = flatDistance(node, a, b, c, d, e, 0L);
                    if (distance >= best) {
                        node = after[node];
                        continue;
                    }
                    if (leafOf[node] >= 0) {
                        best = distance;
                        found = leafOf[node];
                    }
                    node++;
                }
                nearest[layer] = best;
                winner[layer] = found;
            }
            started = true;
        }

        /** The first of the nearest boxes at this height; its distance is {@link #pickedDistance()}. */
        public int pick(long height) {
            long best = Long.MAX_VALUE;
            int leaf = -1;
            for (int layer = 0; layer < layers; layer++) {
                long distance = nearest[layer] + square(outside(layerMin[layer], layerMax[layer], height));
                if (distance < best || distance == best && winner[layer] < leaf) {
                    best = distance;
                    leaf = winner[layer];
                }
            }
            picked = best;
            return leaf;
        }

        public long pickedDistance() {
            return picked;
        }

        public long distanceTo(int leaf, long height) {
            int node = nodeOfLeaf[leaf];
            int at = node * STRIDE + HEIGHT * 2;
            return flatDistance(node, a, b, c, d, e, 0L) + square(outside(bounds[at], bounds[at + 1], height));
        }
    }

    /** Takes the tree in walking order: a branch is opened, its children follow, then it is closed. */
    public static final class Builder {
        private long[] bounds = new long[STRIDE * 64];
        private int[] after = new int[64];
        private int[] leafOf = new int[64];
        private int[] nodeOfLeaf = new int[64];
        private int nodes;
        private int leaves;
        private boolean unusual;

        /** Seven pairs of min and max. */
        public int open(long[] box) {
            if (nodes == after.length) {
                bounds = Arrays.copyOf(bounds, bounds.length * 2);
                after = Arrays.copyOf(after, nodes * 2);
                leafOf = Arrays.copyOf(leafOf, nodes * 2);
            }
            for (int i = 0; i < STRIDE; i++) {
                unusual |= !usual(box[i]);
                bounds[nodes * STRIDE + i] = box[i];
            }
            leafOf[nodes] = -1;
            return nodes++;
        }

        public void close(int node) {
            after[node] = nodes;
        }

        public void leaf(long[] box) {
            int node = open(box);
            close(node);
            if (leaves == nodeOfLeaf.length) nodeOfLeaf = Arrays.copyOf(nodeOfLeaf, leaves * 2);
            leafOf[node] = leaves;
            nodeOfLeaf[leaves++] = node;
        }

        /** Null if the tree does not suit this method: no boxes, too many layers, huge numbers or a box outside its branch. */
        public LayeredBoxes build() {
            if (unusual || leaves == 0) return null;
            int[] layersOf = new int[nodes];
            long[] layerMin = new long[MAX_LAYERS];
            long[] layerMax = new long[MAX_LAYERS];
            int layers = 0;
            // Children come after their branch, so going backwards every branch finds its children done.
            for (int node = nodes - 1; node >= 0; node--) {
                if (leafOf[node] >= 0) {
                    long min = bounds[node * STRIDE + HEIGHT * 2];
                    long max = bounds[node * STRIDE + HEIGHT * 2 + 1];
                    int layer = 0;
                    while (layer < layers && (layerMin[layer] != min || layerMax[layer] != max)) layer++;
                    if (layer == layers) {
                        if (layers == MAX_LAYERS) return null;
                        layerMin[layers] = min;
                        layerMax[layers++] = max;
                    }
                    layersOf[node] = 1 << layer;
                    continue;
                }
                for (int child = node + 1; child < after[node]; child = after[child]) {
                    if (!holds(node, child)) return null;
                    layersOf[node] |= layersOf[child];
                }
            }
            return new LayeredBoxes(this, layersOf, layerMin, layerMax, layers);
        }

        private boolean holds(int node, int child) {
            for (int i = 0; i < STRIDE; i += 2) {
                if (bounds[child * STRIDE + i] < bounds[node * STRIDE + i]) return false;
                if (bounds[child * STRIDE + i + 1] > bounds[node * STRIDE + i + 1]) return false;
            }
            return true;
        }
    }
}
