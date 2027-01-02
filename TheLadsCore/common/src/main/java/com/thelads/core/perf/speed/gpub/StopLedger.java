package com.thelads.core.perf.speed.gpub;

/**
 * Remembers what the commands since the last full stop (a barrier over everything) touch, and says whether the next command
 * has to wait for them. The game makes a stop after every command; here the stop is only owed, and is made before the first
 * command that needs it.
 *
 * <p>Three kinds of commands are known: a pass (reads buffers, reads and writes pictures), a copy into a buffer and a command on
 * pictures. Everything else makes the owed stop first. In doubt the answer is always "stop". Render thread only.
 *
 * <p>Order of calls for a known command: {@code ...Clashes}, if true make the stop and call {@link #stopMade}, {@code note...},
 * the command itself, {@link #commandDone} where the game wants its stop, {@link #commandLeft} at the very end.
 */
public final class StopLedger {
    /** Buffer ranges kept between two stops. When they are used up the next copy stops. */
    private static final int RANGES = 64;

    private final HandleMarks passBuffers = new HandleMarks(256);
    private final HandleMarks pictures = new HandleMarks(128);
    private final long[] rangeBuffer = new long[RANGES];
    private final long[] rangeFrom = new long[RANGES];
    private final long[] rangeTo = new long[RANGES];
    private final boolean[] rangeWritten = new boolean[RANGES];
    private int ranges;

    private boolean owed;
    /** Something was recorded that is not in the lists. */
    private boolean blind;
    /** The command being recorded now was checked and noted. */
    private boolean admitted;
    private boolean passWatched;

    /** A stop is owed and the command being recorded was not checked: make it now. */
    public boolean stopDue() {
        return this.owed && !this.admitted;
    }

    public boolean owed() {
        return this.owed;
    }

    /** Everything recorded so far is finished before whatever comes next. */
    public void stopMade() {
        this.owed = false;
        this.blind = false;
        this.ranges = 0;
        this.passBuffers.clear();
        this.pictures.clear();
    }

    /** The lists are no longer complete. */
    public void loseTrack() {
        this.blind = true;
        this.admitted = false;
    }

    // ---- passes ----

    /** A pass has begun whose bindings are reported here. */
    public void passWatched() {
        this.passWatched = true;
    }

    public void passBuffer(long buffer) {
        this.passBuffers.add(buffer);
    }

    public void passPicture(long picture) {
        this.pictures.add(picture);
    }

    /** The pass ended and its stop is left owed. */
    public void passDone() {
        if (!this.passWatched) this.blind = true;
        this.passWatched = false;
        this.owed = true;
    }

    // ---- copies and picture commands ----

    /** New data from the processor into a buffer. Its source is fresh memory that no other command knows. */
    public boolean uploadClashes(long target, long from, long size) {
        return this.blind || this.ranges + 1 > RANGES || this.writeClashes(target, from, size);
    }

    public void noteUpload(long target, long from, long size) {
        this.addRange(target, from, size, true);
        this.admitted = true;
    }

    public boolean copyClashes(long source, long sourceFrom, long target, long targetFrom, long size) {
        // Passes only read buffers, so a source they use is no reason to wait.
        return this.blind || this.ranges + 2 > RANGES || this.overlaps(source, sourceFrom, size, true) || this.writeClashes(target, targetFrom, size);
    }

    public void noteCopy(long source, long sourceFrom, long target, long targetFrom, long size) {
        this.addRange(source, sourceFrom, size, false);
        this.addRange(target, targetFrom, size, true);
        this.admitted = true;
    }

    /** A command that reads or writes pictures (the same one twice if there is only one). */
    public boolean pictureClashes(long one, long other) {
        return this.blind || this.pictures.contains(one) || this.pictures.contains(other);
    }

    public void notePicture(long one, long other) {
        this.pictures.add(one);
        this.pictures.add(other);
        this.admitted = true;
    }

    /** The game wants its stop after a command. True: the command is known, the stop is owed. False: make it. */
    public boolean commandDone() {
        if (!this.admitted) return false;
        this.admitted = false;
        this.owed = true;
        return true;
    }

    /** The command's method is left, normally or by an error. */
    public void commandLeft() {
        if (!this.admitted) return;
        this.admitted = false; // it never asked for its stop: nothing certain is known about it
        this.blind = true;
        this.owed = true;
    }

    private boolean writeClashes(long buffer, long from, long size) {
        return this.passBuffers.contains(buffer) || this.overlaps(buffer, from, size, false);
    }

    private boolean overlaps(long buffer, long from, long size, boolean onlyWritten) {
        for (int i = 0; i < this.ranges; i++) {
            if (this.rangeBuffer[i] == buffer && from < this.rangeTo[i] && this.rangeFrom[i] < from + size && (this.rangeWritten[i] || !onlyWritten)) {
                return true;
            }
        }
        return false;
    }

    private void addRange(long buffer, long from, long size, boolean written) {
        int at = this.ranges;
        this.rangeBuffer[at] = buffer;
        this.rangeFrom[at] = from;
        this.rangeTo[at] = from + size;
        this.rangeWritten[at] = written;
        this.ranges = at + 1;
    }
}
