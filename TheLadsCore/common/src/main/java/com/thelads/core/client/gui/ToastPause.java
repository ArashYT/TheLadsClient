package com.thelads.core.client.gui;

/**
 * No toast over the Lads menu: while a {@link Menu} screen is open the toast manager is skipped (nothing drawn, queued toasts wait), and
 * the toasts' clock stands still, so a toast that was already up does not age either.
 */
public final class ToastPause {
    /** A screen of the Lads menu. */
    public interface Menu {}

    private static long lost, since = -1;

    private ToastPause() {}

    /** Call before the toasts update or draw, with the open screen; true = skip them. */
    public static boolean hold(Object screen, long now) {
        if (screen instanceof Menu) {
            if (since < 0) since = now;
            return true;
        }
        if (since >= 0) {
            lost += now - since;
            since = -1;
        }
        return false;
    }

    /** The toasts' time: the real one minus everything spent in the menu. */
    public static long clock(long now) {
        return (since < 0 ? now : since) - lost;
    }
}
