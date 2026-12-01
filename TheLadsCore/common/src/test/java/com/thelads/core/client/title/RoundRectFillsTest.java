package com.thelads.core.client.title;

import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.client.gui.MenuGraphics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The merged-strip rounded rectangles cover every pixel exactly as often as the old column + corner-piece fills (so translucent colours blend the same), with fewer fills. */
class RoundRectFillsTest {
    private static final int SIZE = 40;

    /** Counts how often each pixel is filled; fill swaps reversed corners like vanilla's. */
    private static final class Coverage implements LadsGraphics {
        final int[][] hits = new int[SIZE][SIZE];
        int fills;
        @Override public void fill(int minX, int minY, int maxX, int maxY, int color) {
            fills++;
            for (int y = Math.min(minY, maxY); y < Math.max(minY, maxY); y++)
                for (int x = Math.min(minX, maxX); x < Math.max(minX, maxX); x++) hits[y][x]++;
        }
        @Override public void drawText(String text, int x, int y, int color, boolean shadow) {}
        @Override public void drawCenteredText(String text, int centerX, int y, int color, boolean shadow) {}
        @Override public int textWidth(String text) { return text.length() * 6; }
        @Override public int fontHeight() { return 9; }
        @Override public void pushPose() {}
        @Override public void popPose() {}
        @Override public void translate(float x, float y) {}
        @Override public void scale(float sx, float sy) {}
        @Override public void enableScissor(int minX, int minY, int maxX, int maxY) {}
        @Override public void disableScissor() {}
        @Override public void blit(String texture, int x, int y, int u, int v, int width, int height) {}
        @Override public void drawHead(String username, String uuid, int x, int y, int size) {}
        @Override public int getScaledWidth() { return SIZE; }
        @Override public int getScaledHeight() { return SIZE; }
    }

    /** TitleScreenTheme.roundRect before the merge. */
    private static void oldRoundRect(LadsGraphics g, int x, int y, int w, int h, int radius, int color) {
        int r = Math.min(radius, Math.min(w, h) / 2);
        g.fill(x + r, y, x + w - r, y + h, color);
        g.fill(x, y + r, x + r, y + h - r, color);
        g.fill(x + w - r, y + r, x + w, y + h - r, color);
        for (int row = 0; row < r; row++) {
            int inset = r - (int)Math.sqrt(r * r - (r - row - 1) * (r - row - 1));
            g.fill(x + inset, y + row, x + r, y + row + 1, color);
            g.fill(x + w - r, y + row, x + w - inset, y + row + 1, color);
            g.fill(x + inset, y + h - row - 1, x + r, y + h - row, color);
            g.fill(x + w - r, y + h - row - 1, x + w - inset, y + h - row, color);
        }
    }

    /** MenuGraphics.round before the merge. */
    private static void oldRound(LadsGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        int r = Math.min(4, Math.min(w, h) / 2);
        g.fill(x + r, y, x + w - r, y + h, color);
        g.fill(x, y + r, x + r, y + h - r, color);
        g.fill(x + w - r, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int inset = i == 0 ? 2 : i == 1 ? 1 : 0;
            g.fill(x + inset, y + i, x + r, y + i + 1, color);
            g.fill(x + w - r, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + r, y + h - i, color);
            g.fill(x + w - r, y + h - i - 1, x + w - inset, y + h - i, color);
        }
    }

    @Test
    void roundRectCoversTheSamePixelsWithFewerFills() {
        for (int w = 0; w <= 30; w++) for (int h = 0; h <= 30; h++) for (int radius = 0; radius <= 12; radius++) {
            Coverage before = new Coverage(), after = new Coverage();
            oldRoundRect(before, 4, 4, w, h, radius, 0x80FFFFFF);
            TitleScreenTheme.roundRect(after, 4, 4, w, h, radius, 0x80FFFFFF);
            String at = "w=" + w + " h=" + h + " radius=" + radius;
            assertArrayEquals(before.hits, after.hits, at);
            assertTrue(after.fills <= before.fills, at);
        }
        Coverage before = new Coverage(), after = new Coverage();
        oldRoundRect(before, 0, 0, 120 / 4, 20, 5, -1);
        TitleScreenTheme.roundRect(after, 0, 0, 120 / 4, 20, 5, -1);
        assertEquals(23, before.fills);
        assertEquals(5, after.fills);
    }

    @Test
    void menuRoundCoversTheSamePixelsWithFewerFills() {
        for (int w = 0; w <= 30; w++) for (int h = 0; h <= 30; h++) {
            Coverage before = new Coverage(), after = new Coverage();
            oldRound(before, 4, 4, w, h, 0x80FFFFFF);
            MenuGraphics.round(after, 4, 4, w, h, 0x80FFFFFF);
            String at = "w=" + w + " h=" + h;
            assertArrayEquals(before.hits, after.hits, at);
            assertTrue(after.fills <= before.fills, at);
        }
    }
}
