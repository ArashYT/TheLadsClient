package com.thelads.core.v26_2.speed.mema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import java.util.BitSet;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class SharingTest {
    private static String copy(String text) {
        return new String(text.toCharArray());
    }

    @Test
    void firstOfEqualValuesWins() {
        InternTable<String, String> table = new InternTable<>(10);
        String first = copy("block/stone"), second = copy("block/stone");
        assertSame(first, table.share(first, first));
        assertSame(first, table.share(second, second));
        assertSame(first, table.find(second));
    }

    @Test
    void fullTableStillSharesWhatItKnows() {
        InternTable<String, String> table = new InternTable<>(1);
        String known = copy("a"), late = copy("b"), lateAgain = copy("b");
        table.share(known, known);
        assertSame(late, table.share(late, late));
        assertSame(lateAgain, table.share(lateAgain, lateAgain));
        assertSame(known, table.share(copy("a"), copy("a")));
    }

    @Test
    void closedTableReturnsItsInput() {
        InternTable<String, String> table = new InternTable<>(10);
        table.share("a", "a");
        table.close();
        String other = copy("a");
        assertSame(other, table.share(other, other));
        table.open();
        assertSame(other, table.share(other, other));
    }

    @Test
    void windowClosesAfterTheLastOverlappingReload() {
        InternTable<String, String> table = new InternTable<>(10);
        LoadWindow window = new LoadWindow(true, table);
        assertTrue(table.isOpen());
        CompletableFuture<Void> first = new CompletableFuture<>(), second = new CompletableFuture<>();
        window.follow(first);
        window.follow(second);
        first.complete(null);
        assertTrue(table.isOpen());
        second.completeExceptionally(new IllegalStateException("reload failed"));
        assertFalse(table.isOpen());
        CompletableFuture<Void> later = new CompletableFuture<>();
        window.follow(later);
        assertTrue(table.isOpen());
        later.complete(null);
        assertFalse(table.isOpen());
    }

    @Test
    void startupOnlyWindowStaysClosed() {
        InternTable<String, String> table = new InternTable<>(10);
        LoadWindow window = new LoadWindow(false, table);
        window.follow(CompletableFuture.completedFuture(null));
        assertFalse(table.isOpen());
        window.follow(new CompletableFuture<>());
        assertFalse(table.isOpen());
    }

    @Test
    void coordinatesCompareByBitsAndAreTrimmed() {
        InternTable<ShareKeys.Coords, DoubleList> table = new InternTable<>(10);
        DoubleList kept = SharedShapes.shareCoords(table, DoubleArrayList.wrap(new double[] {0.0, 0.5, 1.0, 9.0}, 3));
        assertEquals(DoubleArrayList.of(0.0, 0.5, 1.0), kept);
        assertEquals(3, ((DoubleArrayList) kept).elements().length);
        assertSame(kept, SharedShapes.shareCoords(table, DoubleArrayList.wrap(new double[] {0.0, 0.5, 1.0})));
        assertNotSame(kept, SharedShapes.shareCoords(table, DoubleArrayList.wrap(new double[] {-0.0, 0.5, 1.0})));
    }

    @Test
    void elementsCompareByIdentityOrderAndArrayType() {
        String a = copy("a"), b = copy("b");
        ShareKeys.Elements key = new ShareKeys.Elements(new Comparable<?>[] {a, b});
        ShareKeys.Elements same = new ShareKeys.Elements(new Comparable<?>[] {a, b});
        assertEquals(key, same);
        assertEquals(key.hashCode(), same.hashCode());
        assertNotEquals(key, new ShareKeys.Elements(new Comparable<?>[] {b, a}));
        assertNotEquals(key, new ShareKeys.Elements(new Comparable<?>[] {copy("a"), b}));
        assertNotEquals(key, new ShareKeys.Elements(new Comparable<?>[] {a}));
        assertNotEquals(key, new ShareKeys.Elements(new String[] {a, b}));
    }

    @Test
    void gridsDifferByBoundsSizeAndVoxels() {
        BitSet roomy = new BitSet(512), tight = new BitSet(4);
        roomy.set(1);
        tight.set(1);
        ShareKeys.Grid grid = new ShareKeys.Grid(2, 2, 1, 0, 1, 0, 1, 2, 1, roomy);
        ShareKeys.Grid same = new ShareKeys.Grid(2, 2, 1, 0, 1, 0, 1, 2, 1, tight);
        assertEquals(grid, same);
        assertEquals(grid.hashCode(), same.hashCode());
        assertNotEquals(grid, new ShareKeys.Grid(2, 1, 2, 0, 1, 0, 1, 2, 1, tight));
        assertNotEquals(grid, new ShareKeys.Grid(2, 2, 1, 0, 0, 0, 1, 2, 1, tight));
        assertNotEquals(grid, new ShareKeys.Grid(2, 2, 1, 0, 1, 0, 1, 2, 1, new BitSet()));
    }

    @Test
    void slicesNeedTheSameGridObject() {
        String grid = copy("grid");
        ShareKeys.Coords x = new ShareKeys.Coords(new double[] {0, 1}), y = new ShareKeys.Coords(new double[] {0, 0.5});
        ShareKeys.Slice key = new ShareKeys.Slice(grid, "X", 0, x, y);
        assertEquals(key, new ShareKeys.Slice(grid, "X", 0, new ShareKeys.Coords(new double[] {0, 1}), y));
        assertNotEquals(key, new ShareKeys.Slice(copy("grid"), "X", 0, x, y));
        assertNotEquals(key, new ShareKeys.Slice(grid, "X", 1, x, y));
        assertNotEquals(key, new ShareKeys.Slice(grid, "X", 0, y, x));
    }
}
