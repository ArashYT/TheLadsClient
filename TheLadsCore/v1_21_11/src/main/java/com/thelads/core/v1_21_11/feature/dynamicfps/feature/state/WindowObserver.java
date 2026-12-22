// GLFW implementation for Minecraft 1.21.11. Dynamic FPS policy remains MIT-derived.
package com.thelads.core.v1_21_11.feature.dynamicfps.feature.state;
import org.lwjgl.glfw.GLFW;
import com.thelads.core.v1_21_11.feature.dynamicfps.DynamicFPSMod;
public final class WindowObserver {
    private final long address;
    private long previousFlags;
    private boolean isFocused, isHovered, isIconified;
    public WindowObserver(long address) { this.address = address; previousFlags = flags(); refresh(); }
    private static final int FOCUSED = 1, HOVERED = 2, ICONIFIED = 4;
    private long flags() {
        return (GLFW.glfwGetWindowAttrib(address, GLFW.GLFW_FOCUSED) == GLFW.GLFW_TRUE ? FOCUSED : 0)
            | (GLFW.glfwGetWindowAttrib(address, GLFW.GLFW_HOVERED) == GLFW.GLFW_TRUE ? HOVERED : 0)
            | (GLFW.glfwGetWindowAttrib(address, GLFW.GLFW_ICONIFIED) == GLFW.GLFW_TRUE ? ICONIFIED : 0);
    }
    public long address() { return address; }
    public boolean isFocused() { return isFocused; }
    public boolean isHovered() { return isHovered; }
    public boolean isIconified() { return isIconified; }
    private void refresh() { long f = flags(); isFocused = (f & FOCUSED) != 0; isHovered = (f & HOVERED) != 0; isIconified = (f & ICONIFIED) != 0; }
    /** 1.9.12 perf: window attributes are read at most every 50 ms, and at once when vanilla's own focus flag (set by the
     *  focus event) disagrees with ours, so the click that focuses the window is still seen by ClickIgnoreHandler. */
    private long nextPoll;

    public void poll() {
        long now = System.nanoTime();
        if (now - nextPoll < 0 && net.minecraft.client.Minecraft.getInstance().isWindowActive() == isFocused) return;
        nextPoll = now + 50_000_000L;
        long current = flags();
        if (current != previousFlags) {
            boolean gainedFocus = (current & FOCUSED) != 0 && (previousFlags & FOCUSED) == 0;
            previousFlags = current;
            refresh();
            if (gainedFocus) ClickIgnoreHandler.onFocus();
            DynamicFPSMod.onStatusChanged(true);
        }
    }
}
