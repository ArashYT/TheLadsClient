package com.thelads.core.v26_2.mcopt.reflex;

import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.backend.vulkan.init.VulkanPNextStruct;
import java.nio.LongBuffer;
import java.util.HashSet;
import java.util.Set;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.AMDAntiLag;
import org.lwjgl.vulkan.KHRPresentId;
import org.lwjgl.vulkan.NVLowLatency2;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkAntiLagDataAMD;
import org.lwjgl.vulkan.VkAntiLagPresentationInfoAMD;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkLatencySleepInfoNV;
import org.lwjgl.vulkan.VkLatencySleepModeInfoNV;
import org.lwjgl.vulkan.VkPhysicalDeviceAntiLagFeaturesAMD;
import org.lwjgl.vulkan.VkPhysicalDevicePresentIdFeaturesKHR;
import org.lwjgl.vulkan.VkPresentIdKHR;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreTypeCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreWaitInfo;
import org.lwjgl.vulkan.VkSetLatencyMarkerInfoNV;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.lwjgl.vulkan.VkSwapchainLatencyCreateInfoNV;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NVIDIA Reflex (VK_NV_low_latency2) and AMD Anti-Lag 2 (VK_AMD_anti_lag) on Minecraft's Vulkan backend. While live, the driver
 * owns the one wait of a frame, right before the input poll: InputLatency26's pacer and FrameCap stand down and the cap goes to
 * the driver. A frame counts as the driver's only if it was opened by {@link #frameStart} and presented; every other frame
 * (minimised, no swapchain, renderFrame called without a poll) keeps FrameCap's wait. Any failure turns it off for the session.
 *
 * <p>Render thread only, except {@link #setMode} and {@link #debugLine}.
 */
public final class Reflex {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final int NONE = 0, NVIDIA = 1, AMD = 2;
    private static final long WAIT_NS = 100_000_000L;
    private static final int MAX_TIMEOUTS = 3;

    private static volatile int wanted = ReflexMixinPlugin.MODE != 0 ? ReflexMixinPlugin.MODE : ReflexMixinPlugin.ANTI_LAG ? 1 : 0;
    private static int mode = wanted, loggedMode;
    private static int api;
    private static boolean dead;
    private static VkDevice device;
    private static long swapchain;
    /** What the driver was last told, -1 = nothing for this swapchain yet. */
    private static int sentMode = -1, sentInterval;
    /** The frame cap handed over by the limiter for the frame just presented; 0 = uncapped. */
    private static int cap;
    /** open: frameStart ran and its frame is not presented yet. presented: the driver may wait at the next frameStart. */
    private static boolean open, presented;
    /** Rises for the whole session, so also within every swapchain; 0 would mean "no id". */
    private static volatile long frameId;
    private static volatile long sleptUs;
    private static long semaphore, semaphoreValue;
    private static boolean signalPending;
    private static int timeouts;

    private Reflex() {}

    /** Native structs, allocated once with the first latency swapchain and kept. */
    private static final class Nv {
        static final VkLatencySleepModeInfoNV MODE = VkLatencySleepModeInfoNV.calloc().sType$Default();
        static final VkLatencySleepInfoNV SLEEP = VkLatencySleepInfoNV.calloc().sType$Default();
        static final VkSetLatencyMarkerInfoNV MARKER = VkSetLatencyMarkerInfoNV.calloc().sType$Default();
        static final LongBuffer SEMAPHORE = MemoryUtil.memCallocLong(1), VALUE = MemoryUtil.memCallocLong(1), ID = MemoryUtil.memCallocLong(1);
        static final VkSemaphoreWaitInfo WAIT = VkSemaphoreWaitInfo.calloc().sType$Default().semaphoreCount(1).pSemaphores(SEMAPHORE).pValues(VALUE);
        static final VkPresentIdKHR PRESENT = VkPresentIdKHR.calloc().sType$Default().swapchainCount(1).pPresentIds(ID);
    }

    private static final class Amd {
        static final VkAntiLagPresentationInfoAMD FRAME = VkAntiLagPresentationInfoAMD.calloc().sType$Default();
        static final VkAntiLagDataAMD DATA = VkAntiLagDataAMD.calloc().sType$Default().pPresentationInfo(FRAME);
    }

    /**
     * 0 off, 1 on, 2 on + boost, from the next frame on. Works without a restart or a new swapchain when the game was started with
     * Reflex on (saved setting or -Dlads.reflex=on|boost, or -Dlads.antilag=on); otherwise the device lacks the extension and only a restart helps.
     */
    public static void setMode(int newMode) {
        wanted = Math.max(0, Math.min(2, newMode));
    }

    /** Whether the driver owns the frame's wait. */
    public static boolean live() {
        return swapchain != 0L && mode != 0 && !dead;
    }

    public static String debugLine() {
        String name = !live() ? "off" : api == AMD ? "anti-lag" : mode == 2 ? "boost" : "on";
        return "Reflex " + name + " slept " + sleptUs + " us frame " + frameId;
    }

    // ---- device creation

    /** Vanilla enables an optional set only when the device lists all its extensions and supports all its features. */
    public static Set<FeatureSet> addFeatureSets(Set<FeatureSet> vanilla) {
        try {
            Set<FeatureSet> all = new HashSet<>(vanilla);
            all.addAll(featureSets());
            return all;
        } catch (Throwable t) {
            off("feature sets: " + t);
            return vanilla;
        }
    }

    /** The set without our extensions, or null if it has none of them. */
    public static FeatureSet withoutOurs(FeatureSet enabled) {
        if (dead) return null;
        Set<String> extensions = new HashSet<>(enabled.extensions());
        Set<VulkanFeature> features = new HashSet<>(enabled.features());
        boolean changed = false;
        for (FeatureSet ours : featureSets()) {
            changed |= extensions.removeAll(ours.extensions());
            features.removeAll(ours.features());
        }
        return changed ? new FeatureSet(enabled.name(), extensions, features) : null;
    }

    private static Set<FeatureSet> featureSets() {
        Set<FeatureSet> sets = new HashSet<>();
        if (ReflexMixinPlugin.MODE != 0) {
            sets.add(new FeatureSet("Lads NVIDIA Reflex",
                Set.of(NVLowLatency2.VK_NV_LOW_LATENCY_2_EXTENSION_NAME, KHRPresentId.VK_KHR_PRESENT_ID_EXTENSION_NAME),
                Set.of(new VulkanFeature(new VulkanPNextStruct(VkPhysicalDevicePresentIdFeaturesKHR.class), "presentId"))));
        }
        if (ReflexMixinPlugin.ANTI_LAG) {
            sets.add(new FeatureSet("Lads AMD Anti-Lag", Set.of(AMDAntiLag.VK_AMD_ANTI_LAG_EXTENSION_NAME),
                Set.of(new VulkanFeature(new VulkanPNextStruct(VkPhysicalDeviceAntiLagFeaturesAMD.class), "antiLag"))));
        }
        return sets;
    }

    // ---- swapchain

    /** Around vkCreateSwapchainKHR; create runs it with the info as it is at that moment. */
    public static int createSwapchain(VkDevice vk, VkSwapchainCreateInfoKHR info, LongBuffer handle, IntSupplier create) {
        if (!dead && swapchain != 0L) { // the destroy hook is missing, so handles can go stale
            swapchain = 0L;
            off("swapchain hooks incomplete");
        }
        if (!dead) pickApi(vk);
        if (dead) return create.getAsInt();
        if (api == AMD) {
            int result = create.getAsInt();
            if (result == VK10.VK_SUCCESS) attach(vk, handle.get(0));
            return result;
        }
        long next = info.pNext();
        int result;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            info.pNext(VkSwapchainLatencyCreateInfoNV.calloc(stack).sType$Default().latencyModeEnable(true));
            result = create.getAsInt();
            info.pNext(next);
        }
        if (result != VK10.VK_SUCCESS) {
            int plain = create.getAsInt();
            if (plain == VK10.VK_SUCCESS) off("latency swapchain failed: " + result);
            return plain;
        }
        attach(vk, handle.get(0));
        return result;
    }

    private static void pickApi(VkDevice vk) {
        var caps = vk.getCapabilities();
        if (ReflexMixinPlugin.MODE != 0 && caps.VK_NV_low_latency2 && caps.VK_KHR_present_id) api = NVIDIA;
        else if (ReflexMixinPlugin.ANTI_LAG && caps.VK_AMD_anti_lag) api = AMD;
        else off("the GPU or its driver does not offer it");
    }

    private static void attach(VkDevice vk, long handle) {
        device = vk;
        swapchain = handle;
        open = presented = false;
        sentMode = -1;
        if (api != NVIDIA) return;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var type = VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default().semaphoreType(VK12.VK_SEMAPHORE_TYPE_TIMELINE).initialValue(0L);
            LongBuffer out = stack.callocLong(1);
            int result = VK10.vkCreateSemaphore(vk, VkSemaphoreCreateInfo.calloc(stack).sType$Default().pNext(type), null, out);
            if (result != VK10.VK_SUCCESS) {
                off("vkCreateSemaphore " + result);
                return;
            }
            semaphore = out.get(0);
            semaphoreValue = 0L;
            signalPending = false;
            timeouts = 0;
            Nv.SEMAPHORE.put(0, semaphore);
            Nv.SLEEP.signalSemaphore(semaphore);
            if (mode != 0) sendMode(sentInterval);
        } catch (Throwable t) {
            off(t.toString());
        }
    }

    /** Right after vkDestroySwapchainKHR, which vanilla only calls on an idle queue. */
    public static void swapchainDestroyed() {
        swapchain = 0L;
        open = presented = false;
        // a signal that never came may still be on its way: that semaphore is left alone
        if (semaphore != 0L && !signalPending) VK10.vkDestroySemaphore(device, semaphore, null);
        semaphore = 0L;
    }

    // ---- frame

    /** Right before the input poll. True = the driver owns this frame's wait, so nothing else may wait here. */
    public static boolean frameStart() {
        if (dead) return false;
        if (swapchain == 0L) {
            if (api == NONE) checkSurface();
            return false;
        }
        try {
            int now = wanted;
            if (now != mode) {
                mode = now;
                if (now == 0) {
                    open = presented = false;
                    loggedMode = 0;
                    disable();
                }
            }
            if (mode == 0) return false;
            int fps = cap;
            cap = 0;
            if (api == AMD) startAmd(fps);
            else startNvidia(fps > 0 ? 1_000_000 / fps : 0);
        } catch (Throwable t) {
            off(t.toString());
        }
        return !dead;
    }

    /** A surface that is set up without having come through createSwapchain never will. */
    private static void checkSurface() {
        GpuSurface surface = Minecraft.getInstance().windowSurface();
        if (surface.currentConfiguration().isEmpty()) return;
        off(surface.isDXGI() ? "the window is presented through DXGI (Prefer DXGI is on)" : "no Vulkan swapchain (OpenGL)");
    }

    private static void startNvidia(int interval) {
        if (presented) {
            presented = false;
            if ((mode != sentMode || interval != sentInterval) && !sendMode(interval)) return;
            if (!sleep(interval)) return;
            if (loggedMode != mode) {
                loggedMode = mode;
                LOGGER.info("[Lads Reflex] active mode={} minIntervalUs={}", mode == 2 ? "boost" : "on", interval);
            }
        }
        frameId++;
        open = true;
        marker(NVLowLatency2.VK_LATENCY_MARKER_SIMULATION_START_NV);
    }

    private static boolean sleep(int interval) {
        long start = System.nanoTime(), value = ++semaphoreValue;
        int result = NVLowLatency2.vkLatencySleepNV(device, swapchain, Nv.SLEEP.value(value));
        if (result != VK10.VK_SUCCESS) {
            off("vkLatencySleepNV " + result);
            return false;
        }
        Nv.VALUE.put(0, value);
        result = VK12.vkWaitSemaphores(device, Nv.WAIT, WAIT_NS + interval * 1_000L);
        sleptUs = (System.nanoTime() - start) / 1_000L;
        signalPending = result != VK10.VK_SUCCESS;
        if (!signalPending) {
            timeouts = 0;
        } else if (result != VK10.VK_TIMEOUT || ++timeouts >= MAX_TIMEOUTS) {
            off(result == VK10.VK_TIMEOUT ? "the driver did not wake the game" : "vkWaitSemaphores " + result);
            return false;
        }
        return true;
    }

    private static boolean sendMode(int interval) {
        int result = NVLowLatency2.vkSetLatencySleepModeNV(device, swapchain,
            Nv.MODE.lowLatencyMode(true).lowLatencyBoost(mode == 2).minimumIntervalUs(interval));
        if (result != VK10.VK_SUCCESS) {
            off("vkSetLatencySleepModeNV " + result);
            return false;
        }
        sentMode = mode;
        sentInterval = interval;
        return true;
    }

    private static void marker(int marker) {
        NVLowLatency2.vkSetLatencyMarkerNV(device, swapchain, Nv.MARKER.presentID(frameId).marker(marker));
    }

    private static void startAmd(int fps) {
        presented = false;
        frameId++;
        open = true;
        long start = System.nanoTime();
        antiLag(AMDAntiLag.VK_ANTI_LAG_MODE_ON_AMD, AMDAntiLag.VK_ANTI_LAG_STAGE_INPUT_AMD, fps);
        sleptUs = (System.nanoTime() - start) / 1_000L;
        sentInterval = fps;
        if (loggedMode == 0) {
            loggedMode = mode;
            LOGGER.info("[Lads Reflex] active mode=anti-lag maxFps={}", fps);
        }
    }

    private static void antiLag(int antiLagMode, int stage, int fps) {
        Amd.FRAME.stage(stage).frameIndex(frameId);
        AMDAntiLag.vkAntiLagUpdateAMD(device, Amd.DATA.mode(antiLagMode).maxFPS(fps));
    }

    /** Ticks, camera and extraction are done; the frame's own rendering starts. */
    public static void renderStart() {
        if (!open || api != NVIDIA) return;
        marker(NVLowLatency2.VK_LATENCY_MARKER_SIMULATION_END_NV);
        marker(NVLowLatency2.VK_LATENCY_MARKER_RENDERSUBMIT_START_NV);
    }

    /** Right before vkQueuePresentKHR; the frame's last submit is a few lines up. */
    public static void presentStart(VkPresentInfoKHR info) {
        if (!open) {
            presented = false;
            return;
        }
        if (api == AMD) {
            antiLag(AMDAntiLag.VK_ANTI_LAG_MODE_ON_AMD, AMDAntiLag.VK_ANTI_LAG_STAGE_PRESENT_AMD, sentInterval);
            return;
        }
        marker(NVLowLatency2.VK_LATENCY_MARKER_RENDERSUBMIT_END_NV);
        Nv.ID.put(0, frameId);
        info.pNext(Nv.PRESENT);
        marker(NVLowLatency2.VK_LATENCY_MARKER_PRESENT_START_NV);
    }

    /** Right after vkQueuePresentKHR. */
    public static void presentEnd(int result) {
        if (!open) return;
        open = false;
        presented = result >= 0;
        if (api == NVIDIA) marker(NVLowLatency2.VK_LATENCY_MARKER_PRESENT_END_NV);
    }

    /** The frame limiter's call: true = the driver takes the cap at the next frameStart, so the limiter must not wait. */
    public static boolean takeCap(int fps) {
        if (!presented || !live()) return false;
        cap = fps;
        return true;
    }

    // ---- off

    private static void disable() {
        sentMode = -1;
        if (api == AMD) antiLag(AMDAntiLag.VK_ANTI_LAG_MODE_OFF_AMD, AMDAntiLag.VK_ANTI_LAG_STAGE_INPUT_AMD, 0);
        else NVLowLatency2.vkSetLatencySleepModeNV(device, swapchain, Nv.MODE.lowLatencyMode(false).lowLatencyBoost(false).minimumIntervalUs(0));
    }

    private static void off(String reason) {
        if (dead) return;
        dead = true;
        open = presented = false;
        LOGGER.info("[Lads Reflex] off: {}", reason);
        if (swapchain == 0L) return;
        try {
            disable();
        } catch (Throwable ignored) {
            // the reason is logged already
        }
    }
}
