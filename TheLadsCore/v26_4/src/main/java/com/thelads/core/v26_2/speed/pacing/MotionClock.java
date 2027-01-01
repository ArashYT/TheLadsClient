package com.thelads.core.v26_2.speed.pacing;

/**
 * Decides which moment a frame shows. Motion looks even when that moment moves on by as much as the pictures on the screen
 * are apart, and a frame does not begin at perfectly even times. Times are System.nanoTime values; render thread only.
 *
 * <p>Without VSync the moment is the exact beginning of the frame (after our frame cap that is its time slot). A frame with a
 * game tick in it arrives later by what the tick costs, so it shows a moment that much later. With VSync and steady frames
 * the moment follows the measured beat of the screen and only slowly the wake-ups. It never goes back.
 */
final class MotionClock {
    private static final int SETTLED_AFTER = 8;
    private static final double LONGEST_FRAME = 250e6, LONGEST_TICK = 50e6, WORTH_SHIFTING = 50e3;

    private long begun, presented, shown;
    private int presents;
    private double gap, beat, scatter = 1;
    private double plainFrame, tickFrame;
    private boolean ticked, onBeat;

    void begin(long now) {
        begun = now;
        ticked = false;
    }

    /** The frame was handed to the screen. */
    void present(long now) {
        if (presents > 0) learnGap(now - presented);
        presented = now;
        presents = Math.min(presents + 1, SETTLED_AFTER);

        double took = now - begun;
        if (took <= 0 || took > LONGEST_FRAME) return;
        if (ticked) tickFrame = towards(tickFrame, Math.min(took, 4 * tickFrame), took, 0.1);
        else plainFrame = towards(plainFrame, Math.min(took, 4 * plainFrame), took, 0.05);
    }

    private static double towards(double mean, double bounded, double first, double share) {
        return mean == 0 ? first : mean + share * (bounded - mean);
    }

    private void learnGap(double step) {
        // One hitch must not move the mean: half to double counts.
        gap = towards(gap, Math.max(0.5 * gap, Math.min(2 * gap, step)), step, 0.2);
        scatter += 0.1 * (Math.min(1, Math.abs(step - gap) / Math.max(1, gap)) - scatter);
        if (Math.abs(beat - gap) > 0.1 * gap) beat = gap;
        else if (Math.abs(step - beat) < 0.5 * beat) beat += 0.02 * (step - beat);
    }

    /** The moment for the frame that begins at {@code now}. */
    long pick(long now, boolean vsync) {
        long moment = now;
        onBeat = false;
        if (vsync && presents == SETTLED_AFTER && shown != 0 && scatter < 0.25 && beat > 0) {
            double slot = shown + Math.max(1, Math.rint((now - shown) / beat)) * beat;
            double off = now - slot;
            if (Math.abs(off) < 0.5 * beat) {
                moment = (long) (slot + 0.1 * off);
                onBeat = true;
            }
        }
        return shown = Math.max(shown, moment);
    }

    /** This frame ran a game tick: the later moment it shows. Called after {@link #pick}. */
    long pickForTick() {
        ticked = true;
        double later = Math.min(tickFrame - plainFrame, LONGEST_TICK);
        if (!onBeat && plainFrame > 0 && tickFrame > 0 && later > WORTH_SHIFTING) shown += (long) later;
        return shown;
    }

    long shown() {
        return shown;
    }
}
