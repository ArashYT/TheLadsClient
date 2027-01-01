package com.thelads.core.v26_2.speed.memb;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicReference;

/** Checks of the Minecraft-free parts of the memb group. Run as a main class, like the other checks of this module. */
public final class SpeedMembChecks {
    public static void main(String[] args) throws Exception {
        glyphPages();
        positionPool();
        writerGate();
        System.out.println("SpeedMembChecks passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void glyphPages() {
        GlyphPage.Builder builder = new GlyphPage.Builder();
        for (int width = 8, slot = 0; width <= 32; width += 8, slot++) {
            check(builder.add(slot * 85, width, -1, width - 1, lines(width)), "width " + width + " kept");
        }
        GlyphPage page = builder.build();
        for (int width = 8, slot = 0; width <= 32; width += 8, slot++) {
            int at = slot * 85;
            check(page.has(at) && page.bitWidth(at) == width && page.left(at) == -1 && page.right(at) == width - 1, "header " + width);
            int[] expected = lines(width);
            for (int l = 0; l < GlyphPage.LINES; l++) check(page.line(at, l) == expected[l], "line " + l + " of width " + width);
        }
        check(!page.has(1), "absent slot");
        check(!new GlyphPage.Builder().add(0, 12, 0, 0, new int[16]), "unknown width refused");
        int[] lossy = new int[16];
        lossy[3] = 1;
        check(!new GlyphPage.Builder().add(0, 8, 0, 0, lossy), "lossy line refused");
        check(!new GlyphPage.Builder().add(0, 8, 200, 0, new int[16]), "edge outside a byte refused");

        GlyphPage.Builder same = new GlyphPage.Builder();
        for (int width = 8, slot = 0; width <= 32; width += 8, slot++) same.add(slot * 85, width, -1, width - 1, lines(width));
        check(same.build().equals(page) && same.build().hashCode() == page.hashCode(), "equal pages");
    }

    private static int[] lines(int width) {
        int[] lines = new int[GlyphPage.LINES];
        for (int l = 0; l < lines.length; l++) lines[l] = (0x9E3779B9 * (l + 1)) & (width == 32 ? -1 : ~(-1 >>> width));
        return lines;
    }

    private static void positionPool() {
        PositionPool<String> pool = new PositionPool<>();
        String first = new String("a"), second = new String("a");
        check(pool.intern(1, 2, 3, first) == first, "first kept");
        check(pool.intern(1, 2, 3, second) == first, "second shares");
        check(pool.intern(3, 2, 1, second) == second, "other position");
        check(pool.intern(-1, 0, 0, first) == first && pool.intern(-1, 0, 0, second) == second, "negative untouched");
        check(pool.intern(64, 0, 0, first) == first && pool.intern(64, 0, 0, second) == second, "far untouched");
    }

    private static void writerGate() throws Exception {
        Holder holder = new Holder();
        VarHandle held = MethodHandles.lookup().findVarHandle(Holder.class, "writer", Object.class);
        RuntimeException report = new RuntimeException("clash");
        WriterGate.enter(held, holder);
        WriterGate.leave(held, holder, t -> report);
        check(holder.writer == null, "free after leave");

        WriterGate.enter(held, holder);
        AtomicReference<Throwable> seen = new AtomicReference<>();
        Thread second = new Thread(() -> {
            try {
                WriterGate.enter(held, holder);
            } catch (Throwable t) {
                seen.set(t);
            }
        });
        second.setDaemon(true);
        second.start();
        while (holder.writer == Thread.currentThread()) Thread.onSpinWait();
        try {
            WriterGate.leave(held, holder, t -> report);
            throw new AssertionError("first writer not told");
        } catch (RuntimeException e) {
            check(e == report, "first writer gets the report");
        }
        second.join(10_000);
        check(seen.get() == report, "second writer gets the report");
        check(holder.writer == null, "free after clash");
    }

    private static final class Holder {
        volatile Object writer;
    }
}
