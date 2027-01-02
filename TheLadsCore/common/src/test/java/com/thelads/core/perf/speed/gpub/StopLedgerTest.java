package com.thelads.core.perf.speed.gpub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StopLedgerTest {
    /** One use of memory by a command; pictures are handles from 100 on and always used whole. */
    private record Use(long handle, long from, long to, boolean write) {
        boolean clashes(Use other) {
            return this.handle == other.handle && (this.write || other.write) && this.from < other.to && other.from < this.to;
        }
    }

    private static void upload(StopLedger ledger, long target, long from, long size) {
        if (ledger.uploadClashes(target, from, size)) ledger.stopMade();
        ledger.noteUpload(target, from, size);
        assertTrue(ledger.commandDone());
        ledger.commandLeft();
    }

    @Test
    void unrelatedCopiesShareOneStop() {
        StopLedger ledger = new StopLedger();
        upload(ledger, 1, 0, 16);
        assertTrue(ledger.stopDue());
        assertFalse(ledger.uploadClashes(1, 16, 16));
        assertFalse(ledger.uploadClashes(2, 0, 16));
        assertTrue(ledger.uploadClashes(1, 15, 1));
        assertTrue(ledger.copyClashes(1, 8, 2, 0, 4)); // reads what was just written
        ledger.stopMade();
        assertFalse(ledger.stopDue());
        assertFalse(ledger.uploadClashes(1, 0, 16));
    }

    @Test
    void readingTheSameSourceTwiceIsFine() {
        StopLedger ledger = new StopLedger();
        ledger.noteCopy(1, 0, 2, 0, 16);
        assertFalse(ledger.stopDue()); // the checked command itself never stops
        assertTrue(ledger.commandDone());
        assertFalse(ledger.copyClashes(1, 0, 3, 0, 16));
        assertTrue(ledger.copyClashes(4, 0, 1, 0, 16)); // writes what is still being read
    }

    @Test
    void aBufferOfThePassIsNotOverwritten() {
        StopLedger ledger = new StopLedger();
        ledger.passWatched();
        ledger.passBuffer(1);
        ledger.passPicture(100);
        ledger.passDone();
        assertTrue(ledger.uploadClashes(1, 0, 4));
        assertFalse(ledger.uploadClashes(2, 0, 4));
        assertFalse(ledger.copyClashes(1, 0, 2, 0, 4));
        assertTrue(ledger.pictureClashes(100, 101));
        assertFalse(ledger.pictureClashes(101, 101));
    }

    @Test
    void unknownPassesAndCommandsStop() {
        StopLedger ledger = new StopLedger();
        ledger.passDone(); // nobody reported its bindings
        assertTrue(ledger.uploadClashes(1, 0, 4));
        ledger.stopMade();
        assertFalse(ledger.commandDone()); // a command that was never checked gets the game's own stop
        ledger.noteUpload(1, 0, 4);
        ledger.commandLeft(); // left by an error
        assertTrue(ledger.stopDue());
        assertTrue(ledger.uploadClashes(9, 0, 4));
        ledger.stopMade();
        ledger.loseTrack();
        assertTrue(ledger.pictureClashes(100, 100));
    }

    @Test
    void aFullListStops() {
        StopLedger ledger = new StopLedger();
        int copies = 0;
        while (!ledger.uploadClashes(1, copies * 4L, 4)) {
            ledger.noteUpload(1, copies * 4L, 4);
            ledger.commandDone();
            copies++;
        }
        assertEquals(64, copies);
    }

    @Test
    void noHazardWithoutAStop() {
        Random random = new Random(26);
        for (int run = 0; run < 300; run++) {
            StopLedger ledger = new StopLedger();
            List<Use> sinceStop = new ArrayList<>();
            for (int step = 0; step < 200; step++) {
                List<Use> uses = new ArrayList<>();
                int kind = random.nextInt(4);
                if (kind == 0) {
                    if (ledger.stopDue()) {
                        ledger.stopMade();
                        sinceStop.clear();
                    }
                    ledger.passWatched();
                    for (int i = random.nextInt(4); i > 0; i--) {
                        long buffer = random.nextInt(8);
                        ledger.passBuffer(buffer);
                        uses.add(new Use(buffer, 0, 1000, false));
                        long picture = 100 + random.nextInt(8);
                        ledger.passPicture(picture);
                        uses.add(new Use(picture, 0, 1, true));
                    }
                    check(sinceStop, uses);
                    ledger.passDone();
                    continue;
                }
                long one = random.nextInt(8);
                long other = random.nextInt(8);
                long oneFrom = random.nextInt(900);
                long otherFrom = random.nextInt(900);
                long size = 1 + random.nextInt(100);
                boolean stop;
                if (kind == 1) {
                    uses.add(new Use(one, oneFrom, oneFrom + size, true));
                    stop = ledger.uploadClashes(one, oneFrom, size);
                } else if (kind == 2) {
                    uses.add(new Use(one, oneFrom, oneFrom + size, false));
                    uses.add(new Use(other, otherFrom, otherFrom + size, true));
                    stop = ledger.copyClashes(one, oneFrom, other, otherFrom, size);
                } else {
                    uses.add(new Use(100 + one, 0, 1, false));
                    uses.add(new Use(100 + other, 0, 1, true));
                    stop = ledger.pictureClashes(100 + one, 100 + other);
                }
                if (stop) {
                    ledger.stopMade();
                    sinceStop.clear();
                }
                if (kind == 1) ledger.noteUpload(one, oneFrom, size);
                else if (kind == 2) ledger.noteCopy(one, oneFrom, other, otherFrom, size);
                else ledger.notePicture(100 + one, 100 + other);
                check(sinceStop, uses);
                assertTrue(ledger.commandDone());
                ledger.commandLeft();
            }
        }
    }

    private static void check(List<Use> sinceStop, List<Use> uses) {
        for (Use use : uses) {
            for (Use earlier : sinceStop) assertFalse(use.clashes(earlier), () -> use + " did not wait for " + earlier);
        }
        sinceStop.addAll(uses);
    }

    @Test
    void marksAgreeWithASet() {
        Random random = new Random(4);
        HandleMarks marks = new HandleMarks(8);
        Set<Long> expected = new HashSet<>();
        for (int i = 0; i < 20_000; i++) {
            long handle = (long) random.nextInt(600) << 12; // handles are often aligned addresses; 0 must work too
            if (random.nextInt(1500) == 0) {
                marks.clear();
                expected.clear();
            }
            assertEquals(expected.contains(handle), marks.contains(handle));
            if (random.nextBoolean()) {
                marks.add(handle);
                expected.add(handle);
            }
            assertEquals(expected.size(), marks.size());
        }
    }
}
