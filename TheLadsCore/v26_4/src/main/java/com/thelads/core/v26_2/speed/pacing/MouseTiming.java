package com.thelads.core.v26_2.speed.pacing;

import com.mojang.blaze3d.platform.SDLEventHandler;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.pacing.mixin.MinecraftSdlAccessor;
import com.thelads.core.v26_2.speed.pacing.mixin.SdlMotionInvoker;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDLTimer;
import org.lwjgl.sdl.SDL_Event;

/**
 * pacing.mouseResample and pacing.mouseLate: when the camera gets what the mouse reported. Both only re-time real reports, and both
 * ask their switch, which holds the server gate, at every step. Render thread only.
 */
public final class MouseTiming {
    /** A shorter wait for the screen is not worth a second look at the mouse. */
    private static final long WORTH_A_LOOK = 300_000;
    private static final int EVENTS = 64;

    private static final MouseFlow FLOW = new MouseFlow();
    /** When the report being handled was made; 0: not known. */
    private static long reportedAt;
    /** Put into the game's sums since they were last emptied: exactly that is replaced by the flow. */
    private static double addedX, addedY;
    private static double frame = 16_666_667;
    private static long lastFrame;
    private static boolean late;
    private static SDL_Event.Buffer events;

    private MouseTiming() {}

    /** SDL notes the time of each report on its own clock. */
    public static void reportStarts(long sdlStamp) {
        if (sdlStamp == 0 || !SpeedFeature.PACING_MOUSE_RESAMPLE.on()) return;
        long age = SDLTimer.SDL_GetTicksNS() - sdlStamp;
        reportedAt = System.nanoTime() - Math.max(0, age);
    }

    public static void reportEnds() {
        reportedAt = 0;
    }

    /** The game added a report to its sums. */
    public static void moved(double x, double y) {
        if (x == 0 && y == 0 || !SpeedFeature.PACING_MOUSE_RESAMPLE.on()) return;
        addedX += x;
        addedY += y;
        FLOW.add(reportedAt != 0 ? reportedAt : System.nanoTime(), x, y, frame);
    }

    /**
     * The game is about to turn the camera by its sums. True: first add {@link #correctionX()} and {@link #correctionY()} to
     * them. False: they stay as they are.
     */
    public static boolean turning(boolean camera) {
        if (!camera || !SpeedFeature.PACING_MOUSE_RESAMPLE.on()) {
            FLOW.clear();
            addedX = addedY = 0;
            return false;
        }
        if (!late) measureFrame(System.nanoTime());
        // After the late look the frame's moment is past: everything due by now.
        FLOW.take(late ? System.nanoTime() : ExactClock.momentOrNow());
        FLOW.takenX -= addedX;
        FLOW.takenY -= addedY;
        addedX = addedY = 0;
        return true;
    }

    public static double correctionX() { return FLOW.takenX; }

    public static double correctionY() { return FLOW.takenY; }

    private static void measureFrame(long now) {
        double step = now - lastFrame;
        lastFrame = now;
        if (step > 0 && step < 250e6) frame += 0.2 * (Math.max(0.5 * frame, Math.min(2 * frame, step)) - frame);
    }

    /** The game waited {@code ns} for the screen, after reading the mouse and before setting the camera: read it once more. */
    public static void screenReady(Minecraft mc, long ns) {
        if (ns < WORTH_A_LOOK || !SpeedFeature.PACING_MOUSE_LATE.on()) return;
        if (mc.player == null || mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return;
        try {
            late = true;
            if (feedWaitingMotion(((MinecraftSdlAccessor) mc).lads$speed$pacing$sdlEvents()) || FLOW.pending()) {
                mc.mouseHandler.handleAccumulatedMovement();
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PACING_MOUSE_LATE, t);
        } finally {
            late = false;
        }
    }

    /** Hands only the motion reports in SDL's queue to the game's own handler; everything else waits for the next poll. */
    private static boolean feedWaitingMotion(SDLEventHandler handler) {
        if (events == null) events = SDL_Event.malloc(EVENTS);
        SDLEvents.SDL_PumpEvents();
        boolean any = false;
        int got;
        do {
            got = SDLEvents.SDL_PeepEvents(events, SDLEvents.SDL_GETEVENT, SDLEvents.SDL_EVENT_MOUSE_MOTION, SDLEvents.SDL_EVENT_MOUSE_MOTION);
            for (int i = 0; i < got; i++) ((SdlMotionInvoker) handler).lads$speed$pacing$motion(events.get(i));
            any |= got > 0;
        } while (got == EVENTS);
        return any;
    }
}
