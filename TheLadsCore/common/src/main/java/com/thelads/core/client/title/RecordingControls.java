package com.thelads.core.client.title;

import com.thelads.core.client.bridge.LadsGraphics;
import java.lang.reflect.Field;

/**
 * Flashback's pause-menu recording controls, redrawn as Lads buttons: which of its buttons is which (by translation key)
 * and the "REC mm:ss" line under the logo. Flashback is optional, so its state is only read by reflection.
 */
public final class RecordingControls {
    /** The widget Flashback captions its controls with. */
    public static final String CAPTION_CLASS = "com.moulberry.flashback.screen.BottomTextWidget";
    private static final String PREFIX = "flashback.recording_controls.";
    private static final int RED = 0xFFFF5A70;
    private static Field recorder;
    private static boolean looked;

    private RecordingControls() {}

    /** The slot of a Flashback control with this translation key, or null for any other button. */
    public static PauseMenuLayout.Slot slot(String key) {
        if (!key.startsWith(PREFIX)) return null;
        return switch (key.substring(PREFIX.length())) {
            case "start" -> PauseMenuLayout.Slot.RECORD;
            case "finish" -> PauseMenuLayout.Slot.REC_FINISH;
            case "pause", "unpause" -> PauseMenuLayout.Slot.REC_PAUSE;
            case "cancel" -> PauseMenuLayout.Slot.REC_CANCEL;
            default -> null;
        };
    }

    /** The Lads label of a control {@link #slot} recognised. */
    public static String label(String key) {
        return switch (key.substring(PREFIX.length())) {
            case "start" -> "Start Recording";
            case "finish" -> "Finish";
            case "pause" -> "Pause";
            case "unpause" -> "Resume";
            default -> "Cancel";
        };
    }

    /** A red dot and "REC mm:ss" (or "PAUSED mm:ss") centred on centerX; nothing while not recording. */
    public static void draw(LadsGraphics g, int centerX, int y) {
        String text = status();
        if (text == null) return;
        int x = centerX - (g.textWidth(text) + 9) / 2;
        g.fill(x + 1, y + 1, x + 4, y + 6, RED);
        g.fill(x, y + 2, x + 5, y + 5, RED);
        g.drawText(text, x + 9, y, RED, true);
    }

    private static String status() {
        try {
            if (!looked) {
                looked = true;
                recorder = Class.forName("com.moulberry.flashback.Flashback").getField("RECORDER");
            }
            Object current = recorder == null ? null : recorder.get(null);
            if (current == null) return null;
            String state = "REC";
            try {
                if ((boolean) current.getClass().getMethod("isPaused").invoke(current)) state = "PAUSED";
                Field ticks = current.getClass().getDeclaredField("writtenTicks");
                ticks.setAccessible(true);
                int seconds = ticks.getInt(current) / 20;
                return String.format(java.util.Locale.ROOT, "%s %02d:%02d", state, seconds / 60, seconds % 60);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return state; // this Flashback keeps its time somewhere else
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null; // no Flashback
        }
    }
}
