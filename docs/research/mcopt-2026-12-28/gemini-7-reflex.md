# G7: NVIDIA Reflex (On and On + Boost) in Minecraft Java 26.4

Target: Minecraft Java **26.4** (Windows, Fabric, JDK 25, LWJGL `3.4.3-mojang` / SDL3 + RenderPearl) inside **Lads Client** (`TheLadsCore`, `TheLadsLauncher`).

> **Verification note on local sources:** `C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\` was not present on this host. All Minecraft 26.4 class, method, field, and bytecode facts below were verified directly via `javap -p -c` against `C:\Users\Administrator\.gradle\caches\fabric-loom\minecraftMaven\net\minecraft\minecraft-merged-deobf\26.4\minecraft-merged-deobf-26.4.jar`, `lwjgl-vulkan-3.4.3-mojang.jar`, and `TheLadsCore` source files in this repository. External API/SDK/mod details were verified via Google Search (`nvidia.com`, `vulkan.org`, `lunarg.com`, `lwjgl.org`, `gpuopen.com`, `intel.com`, `github.com`, `modrinth.com`, `special-k.info`). Anything not directly observed in bytecode/files or cited docs is marked `UNVERIFIED`.

---

## Executive Answers to G7 Questions (1)–(8)

### 1. Does the NVIDIA Reflex SDK work for OpenGL, or only D3D11 / D3D12 / Vulkan?
- **No native OpenGL support.** Official NVIDIA Reflex SDK / NVAPI low-latency functions (`NvAPI_D3D_SetSleepMode`, `NvAPI_D3D_Sleep`, `NvAPI_D3D_SetLatencyMarker`, `NvAPI_D3D12_SetAsyncFrameMarker`) support **D3D11 and D3D12 only**. Vulkan uses either the native driver device extension **`VK_NV_low_latency2`** (Khronos/NVIDIA Vulkan spec) or NVIDIA Streamline's `sl.reflex` / `NvLowLatencyVk.dll` wrapper on top of Vulkan.
- There is **no** `WGL_NV_low_latency` or OpenGL Reflex SDK API. OpenGL applications cannot emit Reflex sleep or PCL pipeline markers directly; they are limited to driver-level Low Latency Mode (`On`/`Ultra` via NVCP/NvAPI DRS), NVIDIA's DXGI swapchain layering (`Prefer layered on DXGI Swapchain`), or application-side fence + sleep pacing (`FramePacer`).

### 2. What graphics backend does Minecraft Java 26.4 use?
- **Mojang's RenderPearl Vulkan backend (`com.mojang.renderpearl.backend.vulkan.VulkanBackend`) is shipped and IS the default in 26.4:**
  - `net.minecraft.client.Options.preferredGraphicsBackend` initializes to `PreferredGraphicsApi.DEFAULT` (verified in `Options` constructor bytecode).
  - `PreferredGraphicsApi.getBackendsToTry()` tries `[VulkanBackend, GlBackend]` for both `DEFAULT` and `VULKAN`, falling back to OpenGL only if Vulkan 1.2 device creation fails. `PreferredGraphicsApi.OPENGL` tries `[GlBackend, VulkanBackend]`.
  - Players can switch manually in `Options -> Video Settings -> Graphics API` (`Prefer Vulkan` / `Prefer OpenGL` / `Default`) or via launch arg (`GameConfig$GameData.forcedGraphicsApi`).
- **Windows Experimental DXGI Present (`D3D12GpuSurface`):**
  - `Options.preferDXGIPresent()` toggles `VulkanDevice.createSurface(long, BooleanSupplier, boolean)` between `VulkanGpuSurface` (native `VkSwapchainKHR` + `vkQueuePresentKHR`) and `D3D12GpuSurface` (Vulkan texture blitted into shared D3D12 resources + `DXGISwapchain3.present(...)` via `VK_KHR_external_memory_win32` and `VK_KHR_external_semaphore_win32`).
- **Lads Client 26.4 behaviour (`TheLadsCore`):**
  - Verified in `ShaderToggle.java:13-16` and `GraphicsCompatibility.java:7-8`: `TheLadsLauncher` suspends Iris (`lads-renderer.json`: `{"Vulkan":true,"SuspendedMods":["iris"]}`) so Lads Client 26.4 **launches on Vulkan by default** (`Sodium 0.9.4` supports Vulkan natively on 26.4). Only when the user explicitly enables shaders (`ShaderToggleScreen26.java:117`) does Lads Client restart on **OpenGL with Iris 1.12.5**. Older profiles (`1.21.11`, `1.21.1`, `1.20.1`, `1.8.9`) are OpenGL-only.

### 3. Existing mods & tools for Reflex / low-latency in Minecraft Java
| Tool / Mod | Backend / Scope | Exact Mechanism | Notes for Lads Client 26.4 |
|---|---|---|---|
| **Our `TheLadsCore` (`InputLatency26.java`, `FramePacer.java`)** | 26.4 Vulkan + OpenGL (also 1.8.9–1.21.11) | Hooks `RenderSystem.pollEvents` `HEAD` and `CommandEncoder.submit()` via `InputLatencyMixins26`. Uses RenderPearl `GpuFence` (`GlFence` / Vulkan timeline semaphore) + `PreciseWait.until` (`Thread.yield()` spin) to pace 1 frame ahead. | Already shipped! **Gap:** software fence-spin only—does not call `VK_NV_low_latency2`, `VK_AMD_anti_lag`, or Reflex **Boost**, and steps aside above ~1,250 FPS (`FAST_NS = 800_000L`). |
| **Reflex AntiLag (`Tythee/Minecraft-Reflex`, Modrinth `reflex-antilag`)** | MC 1.7.10–26.4 (Fabric/Forge/NeoForge) | On Vulkan (26.2–26.4), calls `VK_NV_low_latency2` and `VK_AMD_anti_lag` directly via LWJGL without external DLLs; falls back to a software frame-pacing scheduler on OpenGL/Intel. v2.1.0+ adds Frame Warp. | **License: All Rights Reserved (ARR)** (source-available for viewing, cannot bundle/copy code). `InputLatency26.java:29,50-55` already stands down if `reflex`/`reflexantilag` is loaded. |
| **FramePacer (`client-mods.json:156-169`, v1.2.1, MIT)** | Multi-loader (26.1–26.4) | Hybrid sleep loop for **FPS-cap jitter reduction** when a frame limit is set. | Shipped on 26.4; targets FPS-limiter smoothness, **not** GPU render-queue elimination or Reflex. |
| **VulkanMod (`xCollateral`)** | Legacy MC versions | Replaces Blaze3D OpenGL with a custom Vulkan renderer (`UNVERIFIED` whether it ships `VK_NV_low_latency2`). | Obsolete on 26.4 because Mojang's RenderPearl Vulkan is native and incompatible with VulkanMod. |
| **Lunar / Badlion / Feather** | Commercial clients | Lunar & Badlion provide FPS caps and recommend NVCP Low Latency Mode (`javaw.exe`); Feather lets users drop Fabric mods (like `Reflex AntiLag`) into profiles. Neither ships native NvAPI/Vulkan Reflex in core (`UNVERIFIED` for private builds). | No conflict. |
| **LatencyFleX** | Vendor-agnostic (Linux/Wine + Vulkan layer) | Open-source Vulkan implicit layer / middleware intercepting present/submit to emulate Reflex sleep pacing for AMD/Intel/Wine. | Redundant on Windows when `VK_NV_low_latency2` / `VK_AMD_anti_lag` / `FramePacer` are implemented directly in-process. |
| **Special K** | External DLL injector (Windows) | Bridges OpenGL to D3D11/DXGI (`OpenGL-IK`, conceptually similar to `WGL_NV_DX_interop`) and injects Reflex + Latent Sync frame limiter. | Fragile with JVM + SDL3 + RenderPearl Vulkan/D3D12 interop + server anti-cheat heuristics; external injector, unsuitable for shipping in Lads Client. |
| **RTSS (RivaTuner Statistics Server)** | External overlay/limiter | Its "NVIDIA Reflex" limiter mode disables RTSS's own pacer and delegates frame capping to NVIDIA's driver/NvAPI Reflex path (useful for DLSS FG compatibility). | External app; requires manual FPS cap below refresh rate and cannot inject `INPUT_SAMPLE` / `SIMULATION_START` / `RENDERSUBMIT` markers into Minecraft's loop. |

### 4. SDK Licence: may a third-party mod ship or call it?
- **NVIDIA Reflex SDK / Streamline (`NvLowLatencyVk.dll`, `sl.reflex.dll`) / NVAPI C++ SDK:** Governed by proprietary NVIDIA SDK EULAs. They **forbid** standalone redistribution of headers/DLLs, reverse-engineering/emulating NVIDIA APIs, or publishing proprietary SDK binaries in public open-source repos; runtime DLLs may only be bundled as compiled components integrated into a finished product targeting NVIDIA GPUs.
- **Recommended clean-room solution (`VK_NV_low_latency2` & `VK_AMD_anti_lag` via LWJGL):**
  - `VK_NV_low_latency2` and `VK_AMD_anti_lag` are Khronos-registered Vulkan extensions implemented inside the user's installed display driver (`nvoglv64.dll` / `amdvlk64.dll`).
  - **Zero proprietary binaries or headers are shipped:** `org.lwjgl.vulkan.NVLowLatency2` and `org.lwjgl.vulkan.AMDAntiLag` are **BSD-3-Clause** and are **already bundled in `lwjgl-vulkan-3.4.3-mojang.jar`**.
  - For OpenGL driver DRS profile tuning (`nvapi64.dll`), `TheLadsLauncher` (C#) or Java 25 FFM can dynamically load the user's system-installed `nvapi64.dll` from Windows `System32` at runtime without shipping any NVIDIA binary (though NvAPI DRS constant IDs are proprietary/undocumented outside NVAPI headers—check legal counsel or keep DRS setting IDs minimal/verified).

### 5. What "Boost" does (`lowLatencyBoost = true`)
- In both `VkLatencySleepModeInfoNV.lowLatencyBoost(true)` and `NV_SET_SLEEP_MODE_PARAMS.bLowLatencyBoost = true`, **Boost** prevents the NVIDIA GPU from dropping into low-power / idle clock states when the application is **CPU-bound** or GPU utilization is low (e.g., Minecraft PvP, spawn hubs, high tick/chunk-update CPU stalls).
- Without Boost, a GPU idling between CPU-bound frames downclocks; when a heavy frame suddenly submits, the GPU takes milliseconds to ramp clocks back up, causing latency spikes. With Boost enabled, the GPU holds high/boost clocks continuously during active gameplay at the cost of higher power draw and thermals.

### 6. Alternatives when OpenGL blocks true Reflex (Iris shader mode on 26.4, or 1.8.9–1.21.11), ranked
1. **Rank 1 (Default 26.4 non-shader): Don't run OpenGL — use Mojang's RenderPearl Vulkan + `VK_NV_low_latency2` / `VK_AMD_anti_lag`.** True hardware Reflex On + Boost on NVIDIA and Anti-Lag 2 on AMD.
2. **Rank 2 (OpenGL on NVIDIA Windows, driver >= 526.47): NvAPI DRS profile (`Vulkan/OpenGL present method = Prefer layered on DXGI Swapchain` + `Low Latency Mode = On/Ultra`) + `FramePacer`**. Routing OpenGL through a DXGI Flip Model swapchain gives Windows Independent Flip (eliminating DWM composition frame buffering in borderless windowed mode, which `BorderlessWindow` uses!), while `PRERENDERLIMIT` (`0x007BA09E`) / Low Latency Mode caps the driver queue. *Caveat:* `Ultra` can micro-stutter when CPU-bound; must be applied before OpenGL context creation (ideal in `TheLadsLauncher`).
3. **Rank 3 (OpenGL cross-vendor — NVIDIA/AMD/Intel, and fallback everywhere): `FramePacer` + `GlFence`/`glFenceSync` before `pollEvents`**, upgraded with a **Windows High-Resolution Waitable Timer** (`CreateWaitableTimerExW`) instead of `Thread.yield()` spin. Limits render queue to 1 frame across all GPU vendors.
4. **Rank 4 (AMD Anti-Lag 2 & Intel XeLL):**
   - **AMD Anti-Lag 2:** `VK_AMD_anti_lag` (`vkAntiLagUpdateAMD`) works natively on **Vulkan 26.4** via LWJGL `AMDAntiLag`. No OpenGL SDK exists (driver-only Radeon Anti-Lag toggle).
   - **Intel XeLL (`libxell.dll`):** Part of proprietary Intel XeSS 2/3 SDK (`xellSetSleepMode`); supports **D3D12** (and Vulkan in newer XeSS 2.x/3 builds — `UNVERIFIED` whether standalone XeLL works on RenderPearl Vulkan without XeSS-FG), **no OpenGL support**, requires bundling `libxell.dll`. Not worth bundling while `FramePacer` covers Intel on both OpenGL and Vulkan.

### 7. Native API calls from Java 25 & retrieving HWND
- **API binding choices in JDK 25:**
  1. **LWJGL `3.4.3-mojang` (First choice for Vulkan Reflex & Anti-Lag 2):** `org.lwjgl.vulkan.NVLowLatency2` and `org.lwjgl.vulkan.AMDAntiLag` are **already on the 26.4 classpath** in `lwjgl-vulkan-3.4.3-mojang.jar` (verified via `jar tf` + `javap`). Zero JNI, zero FFM marshaling, zero native DLLs.
  2. **Java 25 FFM API (`java.lang.foreign.Linker`, `SymbolLookup`, `Arena`, `MemorySegment`) (First choice for Win32 / NvAPI):** Built into JDK 25; **Mojang's RenderPearl itself already uses `java.lang.foreign`** in `com.mojang.renderpearl.util.dx.COMUnknown` (`Arena.ofConfined()`, `SymbolLookup`, `FunctionDescriptor`) for D3D12/DXGI. Ideal for calling `kernel32.dll` (`CreateWaitableTimerExW`) or `nvapi64.dll` (`nvapi_QueryInterface`, `NvAPI_D3D_*`, `NvAPI_DRS_*`) without shipping JNI DLLs. (Ensure `--enable-native-access=ALL-UNNAMED` or module grant if JVM warns/restricts.)
  3. **JNI:** Avoid — adds C/CMake build + per-architecture `.dll` (`x64`/`arm64`) packaging burden for no gain over LWJGL + FFM.
- **How to get `HWND` in Minecraft 26.4 (CRITICAL CHANGE from 1.21.11):**
  - **26.4 does NOT ship `lwjgl-glfw`!** Mojang migrated `Window` and `SDLEventHandler` to **SDL3 (`lwjgl-sdl-3.4.3-mojang.jar`)**.
  - Verified directly in `D3D12GpuSurface.<init>` bytecode (`minecraft-merged-deobf-26.4.jar`):
    ```java
    long hwnd = SDLProperties.SDL_GetPointerProperty(
        SDLVideo.SDL_GetWindowProperties(window.handle()),
        "SDL.window.win32.hwnd", 0L);
    ```
  - On **older profiles (`1.8.9`–`1.21.11`)** that use GLFW, use `org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(windowHandle)`.

### 8. How to measure the result
1. **Intel PresentMon (v2.x) ETW columns:**
   - `MsAllInputToPhotonLatency` / `MsClickToPhotonLatency`: end-to-end input-event-to-photon latency.
   - `MsUntilDisplayed`: `Present()` call to display scan-out (verifies swapchain/DWM/flip queue is drained, e.g. Borderless DXGI Independent Flip vs composed DWM).
   - `MsUntilRenderComplete` / `MsRenderPresentLatency`: queued GPU work after `Present()`.
   - `MsBetweenPresents` & `MsBetweenDisplayChange`: frame pacing smoothness (p50/p95/p99).
   - `MsInPresentAPI`: verifies wait happens in `vkLatencySleepNV` before input polling rather than stalling inside `vkQueuePresentKHR` / `vkAcquireNextImageKHR`.
2. **NVIDIA FrameView (PCL — PC Latency):**
   - Automatically consumes `VK_NV_low_latency2` / Reflex markers (`vkSetLatencyMarkerNV`) alongside PresentMon ETW to report `PCL` (`Input-to-Frame-Start + Frame-Start-to-Present + Present-to-Displayed`) and 1% low FPS without external hardware.
3. **NVIDIA Reflex Latency Analyzer (LFA):**
   - Hardware ground truth using a Reflex mouse connected to a Reflex G-SYNC monitor + rendering the flash box triggered by `VK_LATENCY_MARKER_TRIGGER_FLASH_NV` (measures full Peripheral + PC + Display end-to-end latency).
4. **In-game `LatencyMeter` + `InputProbe26` (`LADS_VERIFY_INPUT=1`):**
   - Existing `TheLadsCore` automated A/B harness (calibrated GPU load + 8,000 Hz synthetic SDL3 mouse flood) measuring input-read-to-GPU-fence-signaled latency and FPS retention.

---

## Findings

### G7-01 Native NVIDIA Reflex (On + Boost) on 26.4 Vulkan via `org.lwjgl.vulkan.NVLowLatency2`
- Where: `com.mojang.renderpearl.backend.vulkan.VulkanBackend#createDevice`, `VulkanDevice`, `VulkanGpuSurface#configure`/`present`, `VulkanQueue$Submission#close`, `net.minecraft.client.Minecraft#runTick`/`renderFrame`, `com.thelads.core.v26_2.input.InputLatency26` (`InputLatency26.java:66-109`)
- Problem: On 26.4's default Vulkan backend, `InputLatency26` uses software `GpuFence` polling (`VulkanCommandEncoder$1#awaitCompletion`) plus a `Thread.yield()` spin (`PreciseWait.java:50-52`). It cannot query NVIDIA's driver-side optimal sleep target, emits no Reflex PCL markers (`vkSetLatencyMarkerNV`), never tags `vkQueueSubmit2KHR` with `presentID`, and never requests **Boost** clocks (`lowLatencyBoost = true`), leaving CPU-bound scenes vulnerable to GPU downclocking and software spin overhead.
- Fix: Add native `VK_NV_low_latency2` integration (kill switch `-Dlads.reflexNative=false`) on top of RenderPearl Vulkan using LWJGL's already-bundled `org.lwjgl.vulkan.NVLowLatency2`:
  1. In `VulkanBackend#createDevice`, if `VK_NV_low_latency2` is present in `vkEnumerateDeviceExtensionProperties`, append `VK_NV_LOW_LATENCY_2_EXTENSION_NAME` to `VkDeviceCreateInfo.ppEnabledExtensionNames`.
  2. In `VulkanGpuSurface#configure`, attach `VkSwapchainLatencyCreateInfoNV` (`latencyModeEnable = true`) to `VkSwapchainCreateInfoKHR.pNext`, then call `vkSetLatencySleepModeNV(device, swapchain, sleepModeInfo)` with `lowLatencyMode = true`, `lowLatencyBoost = true` (when "On + Boost"), and `minimumIntervalUs` from FPS limit (`0` when uncapped). Create one timeline `VkSemaphore` (`sleepSemaphore`) on `VulkanDevice`.
  3. Per frame (see Exact Per-Frame Call Order below): call `vkLatencySleepNV` + `VK12.vkWaitSemaphores` **before** `RenderSystem.pollEvents`, emit `vkSetLatencyMarkerNV` markers (`INPUT_SAMPLE`, `SIMULATION_START/END`, `RENDERSUBMIT_START/END`, `PRESENT_START/END`), chain `VkLatencySubmissionPresentIdNV` into `VkSubmitInfo2.pNext` inside `VulkanQueue$Submission#close`, and stand down software `FramePacer` fence-polling whenever `VK_NV_low_latency2` is active on that swapchain.
- Thread: Render thread (`VulkanDevice` / `VulkanGpuSurface` / `Minecraft.runTick`). Must stay on the render thread because `SDLEventHandler.pollEvents()`, `VkSubmitInfo2`, and `vkQueuePresentKHR` are render-thread confined.
- Already covered by: `TheLadsCore` `InputLatency26` only does software `GpuFence` pacing (no `VK_NV_low_latency2`, no Boost). External mod `Reflex AntiLag` (`Tythee/Minecraft-Reflex`) does this, is **not** shipped in `client-mods.json`, and is ARR-licensed.
- Gain: **High** — drops GPU-bound queued frames from ~1–2 frames to ~0–1 (typically 10–35 ms at 60–120 FPS, reasoned from NVIDIA Reflex architecture; `UNVERIFIED` by local measurement), eliminates `PreciseWait` yield-spin CPU burn, and prevents GPU clock downclocking spikes in CPU-bound PvP via Boost.
- Risk: Low–Medium. Zero network/packet changes (anti-ban safe). Must verify `VkLatencySubmissionPresentIdNV` monotonically increases `presentID >= 1` (`0` is invalid/ignored in some driver branches) and reset/skip cleanly on `VK_ERROR_OUT_OF_DATE_KHR` swapchain recreation; disable cleanly if `D3D12GpuSurface` (`isDXGI()`) is active (handled by G7-06).
- Proof: A/B via NVIDIA FrameView (`PCL` ms, `1% Low` FPS) + PresentMon (`MsAllInputToPhotonLatency`, `MsUntilDisplayed`) + `InputProbe26` on `arash-legion` (NVIDIA RTX) in both GPU-bound (`qaCopies` / high render distance) and CPU-bound (spawn/entity stress) scenarios with Reflex `Off` vs `On` vs `On + Boost`.
- Ports: **26.4 only** (and 26.2–26.3 RenderPearl Vulkan). 1.8.9–1.21.11 are OpenGL-only.

### G7-02 Native AMD Anti-Lag 2 on 26.4 Vulkan via `org.lwjgl.vulkan.AMDAntiLag`
- Where: `com.mojang.renderpearl.backend.vulkan.VulkanBackend#createDevice`, `VulkanGpuSurface#present`, `net.minecraft.client.Minecraft#runTick` (`RenderSystem.pollEvents`)
- Problem: AMD Radeon users on 26.4 Vulkan currently fall back to `InputLatency26`'s software `GpuFence` + `Thread.yield()` spin, missing hardware driver pacing and frame-index alignment.
- Fix: Gate with `-Dlads.amdAntiLag=false`. In `VulkanBackend#createDevice`, if `VK_AMD_anti_lag` (`AMDAntiLag.VK_AMD_ANTI_LAG_EXTENSION_NAME`) is supported, enable the extension and chain `VkPhysicalDeviceAntiLagFeaturesAMD` (`antiLag = true`) into `VkDeviceCreateInfo.pNext`. Per frame on Vulkan: call `AMDAntiLag.vkAntiLagUpdateAMD` with `VK_ANTI_LAG_MODE_ON_AMD` and `VK_ANTI_LAG_STAGE_INPUT_AMD` (monotonically increasing `frameIndex`) right before `RenderSystem.pollEvents`, and `VK_ANTI_LAG_STAGE_PRESENT_AMD` with the same `frameIndex` right before `KHRSwapchain.vkQueuePresentKHR` in `VulkanGpuSurface#present`. Stand down software `FramePacer` when active.
- Thread: Render thread only (`VkDevice` submission/present thread).
- Already covered by: Nobody in `client-mods.json` (`Tythee/Minecraft-Reflex` has it externally, ARR).
- Gain: Medium–High on AMD Radeon GPUs (eliminates ~1–2 queued GPU frames + spin CPU overhead; reasoned from `VK_AMD_anti_lag` spec, `UNVERIFIED` locally).
- Risk: Low. Zero proprietary DLLs (`AMDAntiLag` is already in `lwjgl-vulkan-3.4.3-mojang.jar`). Keep a guard against missing `antiLag` feature bit even when extension string is advertised.
- Proof: PresentMon `MsAllInputToPhotonLatency` + `MsBetweenPresents` on an AMD RDNA GPU in GPU-bound 26.4 Vulkan scene (Anti-Lag 2 ON vs software `FramePacer` vs OFF).
- Ports: **26.4 only** (26.2–26.3 Vulkan).

### G7-03 Replace `PreciseWait` yield-spin on fence waits with Windows High-Res Waitable Timer (FFM)
- Where: `TheLadsCore/common/src/main/java/com/thelads/core/perf/PreciseWait.java:49-53` (`// ponytail: yield-spin for fence waits (up to a GPU frame per frame of one core while GPU-bound)`)
- Problem: Whenever software `FramePacer` runs (OpenGL with Iris shaders on 26.4, Intel GPUs, `D3D12GpuSurface` fallback, or all `1.8.9`–`1.21.11` profiles), `PreciseWait.until(deadline, stop)` executes `Thread.yield()` in a tight loop for up to an entire GPU frame (`~16 ms` at 60 FPS) waiting on `olderDone` / `previousDone` or the predicted wake deadline. As documented right in `PreciseWait.java:50-51`, this burns up to **1 full CPU core** of power/heat and steals SMT/scheduler time from C2ME/chunk/integrated-server workers.
- Fix: Gate with `-Dlads.waitableTimer=false`. On Windows 10 1803+ / Windows 11, open `kernel32.dll` via JDK 25 `java.lang.foreign.Linker` + `SymbolLookup` once at startup, create a per-render-thread timer handle via `CreateWaitableTimerExW(NULL, NULL, CREATE_WAITABLE_TIMER_HIGH_RESOLUTION /* 0x00000002 */, TIMER_ALL_ACCESS /* 0x1F0003 */)`. In `FramePacer.frameStart`, sleep until `wake - ~250 µs` using `SetWaitableTimerEx` + `WaitForSingleObject` (~0.3–0.5 ms precision without `timeBeginPeriod(1)` global impact), then yield/spin (`Thread.onSpinWait()`) only for the final ~250 µs while polling `previousDone`. Keep `Thread.yield()` fallback for non-Windows or unsupported OS builds.
- Thread: Render thread (`PreciseWait` is render-thread confined). Handle creation can be lazy on render thread or pre-allocated off-thread.
- Already covered by: Nobody (`FramePacer` v1.2.1 only wraps MC's FPS limiter, not `TheLadsCore`'s `PreciseWait` fence-wait path).
- Gain: **Medium** — drops render-thread CPU usage during GPU-bound pacing from ~100% of 1 core down to <5% (reasoned from Windows `CREATE_WAITABLE_TIMER_HIGH_RESOLUTION` ~0.5 ms wake granularity; `UNVERIFIED` locally), freeing CPU/thermal budget for C2ME & boost clocks without sacrificing latency.
- Risk: Low. Pure sleep-mechanism swap; zero gameplay, network, or rendering state impact. Requires fallback if `CreateWaitableTimerExW` returns `NULL` (older OS / Wine).
- Proof: `InputProbe26` log already prints `render thread CPU %` (`InputLatencyQa.java:145-147`) — A/B `render thread CPU %` + `latency mean/p50/p95` under calibrated GPU load in OpenGL/Iris mode.
- Ports: **All profiles** (`26.4`, `1.21.11`, `1.21.1`, `1.20.1`, `1.8.9`) since `PreciseWait` lives in `common`. (Note: 1.8.9/1.20.1 run on JDK 8/17/21? Check JVM version per profile before using `java.lang.foreign`; `26.4` is JDK 25.)

### G7-04 Eliminate double-sleep & move FPS-cap wait before `pollEvents` when Reflex/Pacer is active
- Where: `net.minecraft.client.Minecraft#renderFrame` (`FramerateLimiter.limitDisplayFPS(int)` at bytecode offset `806`), `net.minecraft.client.FramerateLimiter#limitDisplayFPS(int)`, `Minecraft#runTick` (`RenderSystem.pollEvents` at bytecode offset `87`)
- Problem: In vanilla `26.4`, `FramerateLimiter.limitDisplayFPS(int)` runs at the **very end of `renderFrame`**, *before* `runTick` returns to start the next frame and call `RenderSystem.pollEvents`. Even worse, if `FramerateLimiter.limitDisplayFPS` sleeps to enforce an FPS cap (e.g., 141 FPS on 144 Hz G-SYNC) AND `vkLatencySleepNV` / `FramePacer` also tries to sleep, they either double-sleep or `FramerateLimiter` puts the sleep *after* `present()`—though wait: sleeping after `present()` is actually right before the next `pollEvents` if `runTick` immediately loops, EXCEPT `FramerateLimiter` tracks `lastFrameTime` independently of `vkLatencySleepNV`'s GPU feedback loop, causing beat-frequency jitter and conflicting pacing! Also, when `FramePacer` runs alongside `FramePacer 1.2.1` mod (`client-mods.json:156`), both touch `FramerateLimiter`.
- Fix: Gate with `-Dlads.reflexFpsCap=false`. When native Reflex (`VK_NV_low_latency2`) or AMD Anti-Lag 2 is active and user has an FPS cap (`framerateLimit < 260`), feed `minimumIntervalUs = 1_000_000L / limit` into `VkLatencySleepModeInfoNV` (or `maxFPS = limit` into `VkAntiLagDataAMD`) and bypass `FramerateLimiter.limitDisplayFPS` (and disable/guard `framepacer` mod mixin conflict) so **one** driver-synchronized sleep occurs cleanly right before `RenderSystem.pollEvents`.
- Thread: Render thread (`Minecraft.runTick` / `renderFrame`).
- Already covered by: `FramePacer 1.2.1` (`client-mods.json:156`) smooths `FramerateLimiter` only, does not coordinate with `VK_NV_low_latency2` `minimumIntervalUs`.
- Gain: Medium — eliminates beat-jitter / missed-deadline stalls when capped (e.g., VRR 141/237 FPS cap) and saves ~0.5–2 ms frame-time variance (reasoned; `UNVERIFIED` locally).
- Risk: Medium — must check `FramePacer 1.2.1` mixin target on `FramerateLimiter.limitDisplayFPS` to ensure clean coexistence (`@Inject` cancel vs `@Redirect`, or disable redundant FPS cap inside Reflex when `framepacer` handles pure software capping). Must still respect `FramerateLimitTracker` inactivity/minimized caps (`DynamicFPSMod` integration).
- Proof: PresentMon `MsBetweenPresents` p99 / standard deviation + `MsAllInputToPhotonLatency` with FPS cap at 141 FPS on a 144 Hz VRR display (Reflex `minimumIntervalUs` vs `FramerateLimiter` + Reflex).
- Ports: `26.4` (and `26.2`–`26.3`).

### G7-05 Programmatic NVIDIA DRS profile (DXGI Flip Model + Low Latency Mode) for OpenGL / Iris shader mode
- Where: `TheLadsLauncher` (process launch on Windows) or early pre-GL startup before `GlBackend#createWindow` (`net.minecraft.client.Minecraft` constructor)
- Problem: When a player enables shaders (`ShaderToggleScreen26.java`), 26.4 restarts on **OpenGL (`GlBackend` + `GlSurface`)** for Iris 1.12.5, where `VK_NV_low_latency2` does not exist. Legacy OpenGL borderless-windowed presentation (`BorderlessWindow`) routes through DWM desktop composition (adding 1+ display frames of latency unless Independent Flip / DXGI layering is active), and NVIDIA's driver defaults `PRERENDERLIMIT` to application-controlled (up to 3 queued frames).
- Fix: Gate with `-Dlads.nvDrs=false` (launcher option). On NVIDIA Windows drivers (>= 526.47), use `nvapi64.dll` DRS (`NvAPI_DRS_CreateSession`, `NvAPI_DRS_LoadSettings`, `NvAPI_DRS_FindApplicationByName` / create profile for Lads Client's `javaw.exe` path, `NvAPI_DRS_SetSetting`, `NvAPI_DRS_SaveSettings`) **before** launching `javaw.exe` (or before `GlBackend.loadLibrary()`):
  - Set **Vulkan/OpenGL present method** (`OGL_CPL_PREFER_DXPRESENT`) to **Prefer layered on DXGI Swapchain** (`UNVERIFIED` exact numeric enum ID without NVAPI SDK header verification — verify against `NvApiDriverSettings.h` before coding).
  - Set **Low Latency Mode** (`PRERENDERLIMIT` / `0x007BA09E` + `0x1057EB71` — verify exact DRS IDs in `NvApiDriverSettings.h`) to **On** (1 pre-rendered frame) by default, or **Ultra** (`0`) optionally (warn: Ultra can micro-stutter in CPU-bound Minecraft scenes).
- Thread: Launcher / pre-GL init thread (must run before OpenGL context creation; safe to run async in launcher before `Process.Start`, ~5–20 ms once on driver profile check).
- Already covered by: Nobody (`TheLadsCore` does not touch NvAPI DRS).
- Gain: Medium–High in **OpenGL borderless/windowed mode** (saves ~1 frame / 4–16 ms DWM composition lag via DXGI Independent Flip + caps driver queue; reasoned from NVIDIA R526+ DXGI interop docs, `UNVERIFIED` on MC 26.4 OpenGL).
- Risk: Medium. Known NVIDIA driver quirks exist with DXGI layered OpenGL in some driver versions (freezes/flicker on alt-tab or certain overlays), and modifying the global `javaw.exe` profile affects other Java apps unless Lads Client uses its own copied/named runtime binary (e.g., `lads-java.exe` or launcher-scoped profile). Must have a clean rollback/reset toggle.
- Proof: PresentMon `PresentMode` column (`Hardware: Independent Flip` vs `Composed: Flip`) + `MsUntilDisplayed` and `MsAllInputToPhotonLatency` in 26.4 OpenGL + Iris shaders borderless fullscreen.
- Ports: **All OpenGL profiles** (`26.4` w/ Iris, `1.21.11`, `1.21.1`, `1.20.1`, `1.8.9`).

### G7-06 Reflex on 26.4 `D3D12GpuSurface` (`preferDXGIPresent`) via Java 25 FFM -> `nvapi64.dll` (or skip blit)
- Where: `com.mojang.renderpearl.backend.vulkan.D3D12GpuSurface` (`d3d12Device`, `swapchain`, `present()`), `net.minecraft.client.Options#preferDXGIPresent`
- Problem: In 26.4, if the user turns on Windows' experimental `Prefer DXGI Present` (`Options.preferDXGIPresent`), `VulkanDevice#createSurface` instantiates `D3D12GpuSurface` instead of `VulkanGpuSurface`. `D3D12GpuSurface` presents via a **`DXGISwapchain3`** (`BufferCount = 3`) on a **`D3D12Device`**, NOT a `VkSwapchainKHR` — so `VK_NV_low_latency2` has no `VkSwapchainKHR` handle to bind to! Conversely, `D3D12GpuSurface` *does* own a real `ID3D12Device*` (`d3d12Device.address()` via `COMUnknown`, `java.lang.foreign.MemorySegment`)!
- Fix: Two complementary options (gate `-Dlads.reflexD3d12=false`):
  1. **Preferred:** Default `preferDXGIPresent = false` when Reflex is active so `VulkanGpuSurface` uses `VK_NV_low_latency2` natively without the extra D3D12 cross-API blit (`D3D12GpuSurface.blitFromTexture`).
  2. **If user keeps `preferDXGIPresent = true`:** Call `nvapi64.dll` via Java 25 FFM (`nvapi_QueryInterface` + `NvAPI_D3D_SetSleepMode(d3d12Device.address(), ...)`, `NvAPI_D3D_Sleep(...)`, `NvAPI_D3D_SetLatencyMarker(...)`, `NvAPI_D3D12_SetAsyncFrameMarker(...)`) — zero JNI needed because `D3D12Device` already exposes the raw `ID3D12Device*` `MemorySegment` via `COMUnknown#address()`.
- Thread: Render thread (`D3D12GpuSurface` is render-thread confined).
- Already covered by: Nobody.
- Gain: Small–Medium (covers experimental `preferDXGIPresent` users and documents why `VulkanGpuSurface` avoids a redundant blit copy + external semaphore).
- Risk: Medium (relies on `nvapi_QueryInterface` function IDs which must match NvAPI ABI; `UNVERIFIED` exact `NvAPI_D3D12_SetAsyncFrameMarker` behavior with Vulkan-to-D3D12 shared-handle blit).
- Proof: FrameView `PCL` + PresentMon `MsUntilDisplayed` comparing `VulkanGpuSurface + VK_NV_low_latency2` vs `D3D12GpuSurface + NvAPI_D3D`.
- Ports: **26.4 only** (where `D3D12GpuSurface` exists).

### G7-07 Keep GPU Boost active above 1,250 FPS instead of `InputLatency26`'s `STEP_ASIDE`
- Where: `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/input/InputLatency26.java:34-37,122-132` (`FAST_NS = 800_000L`, `SLOW_NS = 1_000_000L`)
- Problem: `InputLatency26` completely disables pacing above ~1,250 FPS (`interval < FAST_NS`) because its software `GpuFence` creation + `Thread.yield()` spin cost 4–6% FPS on `arash-legion`. While stepping aside for software fence-polling at >1,250 FPS makes sense, disabling **Reflex On + Boost** above 1,000 FPS would defeat the **Boost** feature in lightweight/CPU-bound scenes (where FPS is high or spiking and GPU clocks drop)!
- Fix: When `VK_NV_low_latency2` is active, **do not** disable `vkSetLatencySleepModeNV(..., lowLatencyBoost = true)` at high FPS (`STEP_ASIDE` only gates the legacy software `FramePacer` fence loop). When `VK_NV_low_latency2` is active, `vkLatencySleepNV` is a near-zero-cost driver sleep check in CPU-bound frames (returns immediately when GPU queue is empty) while Boost keeps GPU clocks locked high. Add a user toggle in `LowLatencyModule`: `Off` / `On` / `On + Boost` (default `On` or `On + Boost` on AC power, `On` on battery — note `DynamicBatteryChecks` already exists in `TheLadsCore`!).
- Thread: Render thread (and battery-state poll can be async/periodic).
- Already covered by: `InputLatency26.java` has `STEP_ASIDE` (`lads.reflexFast`), which currently has no Boost concept.
- Gain: Small–Medium — preserves 0% FPS loss at >1,250 FPS (no `GpuFence` allocation/polling) while eliminating GPU downclock micro-stutters during sudden particle/chunk/shader bursts in CPU-bound gameplay (reasoned; `UNVERIFIED` locally).
- Risk: Low (higher GPU idle/low-load power when `On + Boost` is selected; auto-downgrade Boost -> On when on laptop battery via `DynamicBatteryChecks`).
- Proof: GPU clock stability (`GPU Core Clock MHz` in FrameView/RTSS) + 0.1% low FPS and `PCL` p99 during CPU-bound world/PvP transitions (`>300` FPS).
- Ports: `26.4` (and `26.2`–`26.3`).

### G7-08 Hardware PCL telemetry (`vkGetLatencyTimingsNV`) & Reflex Analyzer flash (`TRIGGER_FLASH`) in F3 / `InputProbe26`
- Where: `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/input/LowLatencyDebugEntry26.java`, `InputProbe26.java`, `LowLatencyModule.java:36-38`
- Problem: `LatencyMeter.java:10-12` measures input-to-GPU-done by polling a `GpuFence` at 3 fixed hook points (`pollEvents`, `beforeSubmit`, `afterPresent`), so samples quantize to poll intervals and miss **present-to-display scan-out** and **GPU render duration vs driver wait** breakdowns. Also, Lads Client lacks a `VK_LATENCY_MARKER_TRIGGER_FLASH_NV` hook for hardware Reflex Latency Analyzer testing.
- Fix: Gate with `-Dlads.reflexTelemetry=false`. When `VK_NV_low_latency2` is active:
  1. When `LowLatencyModule.debugOverlay` (F3) or `InputProbe26` is enabled, query `NVLowLatency2.vkGetLatencyTimingsNV(vkDevice, swapchain, info)` (returns up to 64 `VkLatencyTimingsFrameReportNV` frames with nanosecond/microsecond timestamps for `simStartTimeUs`, `simEndTimeUs`, `renderSubmitStartTimeUs`, `renderSubmitEndTimeUs`, `presentStartTimeUs`, `presentEndTimeUs`, `driverStartTimeUs`, `driverEndTimeUs`, `osRenderQueueStartTimeUs`, `gpuRenderStartTimeUs`, `gpuRenderEndTimeUs`). Display live `Sim`, `Submit`, `Driver+OSQueue`, `GPU`, and `Total PC` ms in `LowLatencyDebugEntry26`.
  2. Expose an optional QA/module flag (`Reflex Flash Box`) that calls `vkSetLatencyMarkerNV(..., VK_LATENCY_MARKER_TRIGGER_FLASH_NV)` on `attack` / `use` key click and draws a small white flash rectangle on HUD right before `present()`, enabling zero-ambiguity hardware testing with a **Reflex Latency Analyzer** monitor.
- Thread: Render thread (for `vkGetLatencyTimingsNV` / `vkSetLatencyMarkerNV`); formatting/aggregation of stats if logged can run async.
- Already covered by: `LowLatencyTuner.debugLines()` only shows CPU/GPU estimates from `FramePacer`, not hardware driver/OS-queue/GPU timestamps.
- Gain: Tooling/diagnostic gain (sub-microsecond visibility into whether latency comes from MC simulation, OS flip queue, or GPU render, plus hardware LFA validation).
- Risk: Low. Only reads driver ring buffer when F3 overlay or QA probe is active; flash box is strictly opt-in QA/setting (never auto-enabled in normal play).
- Proof: Compare `vkGetLatencyTimingsNV` sum (`gpuRenderEndTimeUs - inputSampleTimeUs`) against FrameView `PCL` and PresentMon `MsAllInputToPhotonLatency` in `InputProbe26`.
- Ports: `26.4` (`26.2`–`26.3` Vulkan).

### G7-09 Swapchain `acquireNextTexture` backpressure happens *after* `pollEvents` in `Minecraft.runTick` -> `renderFrame`
- Where: `net.minecraft.client.Minecraft#runTick` (bytecode offset `87`: `RenderSystem.pollEvents`) vs `Minecraft#renderFrame` (bytecode offset `202`: `windowSurface.acquireNextTexture()`)
- Problem: Verified in `Minecraft` bytecode (`steps/85/output.txt` & `steps/94/output.txt`):
  1. `runTick` calls `RenderSystem.pollEvents(sdlEventHandler)` (reading SDL3 raw mouse/keyboard events),
  2. runs `processQueuedPackets()`, `runAllTasks()`, and `0..10` client `tick()`s,
  3. enters `renderFrame(boolean)` and calls `windowSurface.acquireNextTexture()` (`VulkanGpuSurface` calls `vkAcquireNextImageKHR` with `UINT64_MAX` timeout!).
  If `vkAcquireNextImageKHR` blocks waiting for a free swapchain image (e.g., VSync `FIFO` enabled or swapchain image pool full), the mouse/keyboard input sampled at step (1) **waits across the entire `acquireNextImageKHR` stall AND `tick()`** before `gameRenderer.extract()`/`render()` even begins! Worse, Reflex's `vkLatencySleepNV` assumes the sleep at frame start is the blocking wait and `vkAcquireNextImageKHR` won't stall behind a full FIFO queue.
- Fix:
  1. Keep `vkLatencySleepNV` (or `FramePacer.frameStart`) immediately before `RenderSystem.pollEvents` so input is sampled right after the sleep.
  2. When Reflex is enabled with VSync ON, investigate/test `MAILBOX` vs `FIFO` or `acquireNextTexture()` placement — **note:** do NOT blindly move `acquireNextTexture()` before `pollEvents()` if VSync `FIFO` blocks inside `acquireNextImageKHR` *before* sleeping (`vkLatencySleepNV` handles pacing; on VSync `FIFO`, `vkLatencySleepNV` aligns wake-up to VSync scan-out so `vkAcquireNextImageKHR` does not stall, provided `acquireSemaphores` + swapchain `minImageCount >= 3` are unblocked). Verify in `VulkanGpuSurface#configure` whether Mojang requests `minImageCount` sufficient for non-blocking acquire under `FIFO` (`UNVERIFIED`: check `VulkanGpuSurface.configure` bytecode lines 180–245 for `minImageCount`!).
  3. Additionally, verify `InputOptimizerModule` mouse look freshness: `SDL_PollEvent` populates `MouseHandler` deltas at `pollEvents`, which `turnPlayer` consumes; keeping sleep directly before `pollEvents` + minimizing work between `pollEvents` and `renderFrame` ensures freshest camera rotation.
- Thread: Render thread (`runTick` / `renderFrame`).
- Already covered by: `InputLatency26` already injects at `RenderSystem.pollEvents` `HEAD`, which is correctly placed *before* `pollEvents` (good!).
- Gain: Small–Medium under VSync / triple-buffered stalls (prevents 1 full refresh interval ~4–16 ms of hidden `vkAcquireNextImageKHR` input aging; reasoned, `UNVERIFIED` locally).
- Risk: Low–Medium (swapchain acquire/present ordering is sensitive on Vulkan; test on both `IMMEDIATE` and `FIFO`).
- Proof: Measure `inputSampleTimeUs -> simStartTimeUs` and `presentStartTimeUs -> presentEndTimeUs` in `vkGetLatencyTimingsNV` + PresentMon `MsInPresentAPI` with VSync ON (`FIFO`) vs OFF (`IMMEDIATE`).
- Ports: `26.4` (`26.2`–`26.3`).

### G7-10 Reject external Reflex injectors (Special K / RTSS Reflex / LatencyFleX) & defer Intel XeLL (`libxell.dll`)
- Where: `TheLadsLauncher` / `InputLatency26` diagnostics + compatibility notes
- Problem: Users or modpacks sometimes attempt to inject **Special K**, **RTSS Reflex limiter**, **LatencyFleX**, or bundle **Intel `libxell.dll`**.
  - Special K (`OpenGL-IK`) injects native hooks into DXGI/OpenGL/Vulkan that collide with RenderPearl's own `D3D12GpuSurface`, SDL3 window hooks, and `TheLadsCore` `BorderlessWindow` / `InputLatency26`.
  - RTSS Reflex mode cannot emit MC simulation/input markers and fights `FramerateLimiter` / `FramePacer`.
  - Intel XeLL (`libxell.dll`) is proprietary, has **no OpenGL support**, and targets D3D12 / XeSS-2+ (`UNVERIFIED` standalone Vulkan support without XeSS-FG in RenderPearl).
- Fix: Do **not** ship `libxell.dll`, `NvLowLatencyVk.dll`, `sl.reflex.dll`, or Special K/LatencyFleX wrappers. Instead, let `InputLatency26` auto-select in priority order:
  1. `VK_NV_low_latency2` (NVIDIA Vulkan),
  2. `VK_AMD_anti_lag` (AMD Vulkan),
  3. `FramePacer` + `PreciseWait` (High-Res Waitable Timer) for Intel, OpenGL/Iris, and `D3D12GpuSurface` (with optional NvAPI DRS DXGI-layering on NVIDIA OpenGL).
  Log a diagnostic warning in `InputLatency26.init()` if external injector DLLs (`SpecialK64.dll`, `RTSSHooks64.dll`) are detected alongside native Reflex so QA/support doesn't chase false latency regressions.
- Thread: Startup / main-render init.
- Already covered by: `InputLatency26.java:50-55` already detects `reflexantilag` mod IDs and stands down cleanly.
- Gain: Stability + zero licensing/anti-cheat risk + lower QA noise (reasoned).
- Risk: Very low.
- Proof: Launch/soak stability test (`LADS_VERIFY_INPUT_SOAK=300`) across NVIDIA (Vulkan + OpenGL/Iris), AMD (Vulkan), and Intel (Vulkan + OpenGL).
- Ports: All profiles.

---

## Recommended Design & Exact Per-Frame API Call Order

### Ranked Architecture Options for Lads Client 26.4
1. **Option 1 (Primary — Default 26.4 Vulkan on NVIDIA & AMD):**
   - **NVIDIA GPUs (`VK_NV_low_latency2` via `org.lwjgl.vulkan.NVLowLatency2`):** True hardware NVIDIA Reflex (**Off / On / On + Boost**), zero external DLLs, BSD-3-Clause LWJGL bindings already bundled, native FPS cap via `minimumIntervalUs`, hardware PCL metrics via `vkGetLatencyTimingsNV`.
   - **AMD GPUs (`VK_AMD_anti_lag` via `org.lwjgl.vulkan.AMDAntiLag`):** True hardware AMD Anti-Lag 2, zero external DLLs, already bundled in LWJGL.
2. **Option 2 (Universal Fallback — OpenGL/Iris Shader Mode, Intel GPUs, & Legacy Profiles 1.8.9–1.21.11):**
   - Keep `TheLadsCore`'s `FramePacer` + `GpuFence` (`GlFence` / Vulkan timeline semaphore), upgraded with **Windows `CreateWaitableTimerExW` (`CREATE_WAITABLE_TIMER_HIGH_RESOLUTION`) via Java 25 FFM** in `PreciseWait` (G7-03) to eliminate the 1-core `Thread.yield()` spin.
   - Pair with **NvAPI DRS** in `TheLadsLauncher` (`Prefer layered on DXGI Swapchain` + `Low Latency Mode: On`) for NVIDIA OpenGL/Iris borderless mode (G7-05).
3. **Option 3 (`D3D12GpuSurface` / `preferDXGIPresent = true`):**
   - Either keep `preferDXGIPresent = false` when Reflex is on (recommended—avoids cross-API blit) or bridge via Java 25 FFM `nvapi64.dll` (`NvAPI_D3D_*`) using `D3D12Device.address()` (G7-06).

### Exact Per-Frame API Call Order (26.4 RenderPearl Vulkan + `VK_NV_low_latency2`)

**One-time Device & Swapchain Setup:**
1. `VulkanBackend#createDevice`: Check `VK_NV_low_latency2` extension availability; add `"VK_NV_low_latency2"` to `VkDeviceCreateInfo.ppEnabledExtensionNames`. Create one timeline `VkSemaphore` (`sleepSemaphore`, initial value `0`) on `VulkanDevice`.
2. `VulkanGpuSurface#configure`: Chain `VkSwapchainLatencyCreateInfoNV` (`sType = VK_STRUCTURE_TYPE_SWAPCHAIN_LATENCY_CREATE_INFO_NV`, `latencyModeEnable = true`) into `VkSwapchainCreateInfoKHR.pNext` -> `KHRSwapchain.vkCreateSwapchainKHR(...)`.
3. Immediately after swapchain creation (and whenever Reflex mode or FPS cap changes):
   - `NVLowLatency2.vkSetLatencySleepModeNV(vkDevice, swapchain, VkLatencySleepModeInfoNV{ lowLatencyMode = true, lowLatencyBoost = boost, minimumIntervalUs = (fpsCap > 0 && fpsCap < 260) ? 1_000_000 / fpsCap : 0 })`.

**Per-Frame Loop (`presentId` starts at `1` and increments by `1` every frame):**
1. **Frame Sleep (head of `RenderSystem.pollEvents`, BEFORE reading SDL3 input):**
   - `long waitVal = ++sleepCounter;`
   - `NVLowLatency2.vkLatencySleepNV(vkDevice, swapchain, VkLatencySleepInfoNV{ signalSemaphore = sleepSemaphore, value = waitVal })`
   - `VK12.vkWaitSemaphores(vkDevice, VkSemaphoreWaitInfo{ pSemaphores = [sleepSemaphore], pValues = [waitVal] }, 40_000_000L)` *(blocks thread in kernel until optimal wake-up; zero busy spin)*.
2. **Input Sample (`RenderSystem.pollEvents`):**
   - `NVLowLatency2.vkSetLatencyMarkerNV(vkDevice, swapchain, { presentID = presentId, marker = VK_LATENCY_MARKER_INPUT_SAMPLE_NV })`
   - `SDLEventHandler.pollEvents()` *(reads batched SDL3 raw mouse/keyboard events as late as possible)*.
   - *(Optional LFA test only)* on trigger click: `vkSetLatencyMarkerNV(..., VK_LATENCY_MARKER_TRIGGER_FLASH_NV)`.
3. **Simulation (`Minecraft.runTick` -> `tick()` + `renderFrame()` `update`/`pick`/`extract`):**
   - `NVLowLatency2.vkSetLatencyMarkerNV(vkDevice, swapchain, { presentID = presentId, marker = VK_LATENCY_MARKER_SIMULATION_START_NV })`
   - Run client ticks / `gameRenderer.update` / `pick` / `gameRenderer.extract` (also `windowSurface.acquireNextTexture()`).
   - `NVLowLatency2.vkSetLatencyMarkerNV(vkDevice, swapchain, { presentID = presentId, marker = VK_LATENCY_MARKER_SIMULATION_END_NV })`
4. **Render Command Recording & Submission (`renderFrame` -> `gameRenderer.render()` -> `commandEncoder.submit()`):**
   - `NVLowLatency2.vkSetLatencyMarkerNV(vkDevice, swapchain, { presentID = presentId, marker = VK_LATENCY_MARKER_RENDERSUBMIT_START_NV })`
   - Record passes (`gameRenderer.render()`, `windowSurface.blitFromTexture(...)`).
   - Inside `VulkanQueue$Submission.close()`: attach `VkLatencySubmissionPresentIdNV` (`sType = VK_STRUCTURE_TYPE_LATENCY_SUBMISSION_PRESENT_ID_NV`, `presentID = presentId`) to `VkSubmitInfo2.pNext` -> `KHRSynchronization2.vkQueueSubmit2KHR(vkQueue, submitInfos, 0L)`.
   - `NVLowLatency2.vkSetLatencyMarkerNV(vkDevice, swapchain, { presentID = presentId, marker = VK_LATENCY_MARKER_RENDERSUBMIT_END_NV })`
5. **Present (`VulkanGpuSurface.present()`):**
   - `NVLowLatency2.vkSetLatencyMarkerNV(vkDevice, swapchain, { presentID = presentId, marker = VK_LATENCY_MARKER_PRESENT_START_NV })`
   - `KHRSwapchain.vkQueuePresentKHR(presentQueue, presentInfo)`
   - `NVLowLatency2.vkSetLatencyMarkerNV(vkDevice, swapchain, { presentID = presentId, marker = VK_LATENCY_MARKER_PRESENT_END_NV })`
   - `presentId++`
6. **Frame Limiter (`Minecraft.renderFrame` tail):**
   - Bypass `FramerateLimiter.limitDisplayFPS` when `VK_NV_low_latency2` (or `VK_AMD_anti_lag`) owns the cap via `minimumIntervalUs` / `maxFPS`.
   - *(Optional F3 debug / QA)*: `NVLowLatency2.vkGetLatencyTimingsNV(vkDevice, swapchain, timingsInfo)` to read hardware PCL stage reports.

---

## Ranked Top-10 Table

| Rank | ID | Summary | Est. Gain | Risk | Effort |
|---|---|---|---|---|---|
| 1 | **G7-01** | Native NVIDIA Reflex (`VK_NV_low_latency2` On + Boost) on 26.4 Vulkan via LWJGL | 10–35 ms GPU-bound latency drop + CPU-bound clock stability + 0 spin CPU (reasoned; `UNVERIFIED` locally) | Low–Med | M |
| 2 | **G7-03** | Windows High-Res Waitable Timer (`CreateWaitableTimerExW` via FFM) in `PreciseWait` | Cuts up to ~100% of 1 CPU core yield-spin during OpenGL/Intel pacing (reasoned; `UNVERIFIED` locally) | Low | S |
| 3 | **G7-02** | Native AMD Anti-Lag 2 (`VK_AMD_anti_lag`) on 26.4 Vulkan via LWJGL | 10–30 ms GPU-bound latency drop + 0 spin CPU on AMD GPUs (reasoned; `UNVERIFIED` locally) | Low | S |
| 4 | **G7-04** | Delegate FPS cap to Reflex `minimumIntervalUs` / Anti-Lag `maxFPS` & skip `FramerateLimiter` double-sleep | Eliminates beat-jitter + keeps cap sleep before `pollEvents` (reasoned; `UNVERIFIED` locally) | Med | S |
| 5 | **G7-05** | NvAPI DRS (`Prefer layered on DXGI Swapchain` + LLM On) for OpenGL/Iris borderless mode | ~1 frame (4–16 ms) DWM composition savings in OpenGL borderless (reasoned; `UNVERIFIED` locally) | Med | M |
| 6 | **G7-07** | Keep `VK_NV_low_latency2` Boost active >1,250 FPS (only gate software `FramePacer`) | Prevents GPU downclock spikes in high-FPS/CPU-bound PvP at 0% FPS cost (reasoned) | Low | S |
| 7 | **G7-09** | Audit/align `vkAcquireNextImageKHR` (`FIFO` vs `IMMEDIATE`) with `pollEvents` & sleep | Prevents 4–16 ms hidden input aging on VSync stalls (reasoned; `UNVERIFIED` locally) | Low–Med | S |
| 8 | **G7-08** | `vkGetLatencyTimingsNV` hardware PCL telemetry in F3 & optional LFA flash marker | Exact sub-µs pipeline breakdown + hardware Reflex Analyzer validation | Low | S |
| 9 | **G7-06** | `NvAPI_D3D_*` FFM bridge for `D3D12GpuSurface` (`preferDXGIPresent = true`) or default it off | Reflex coverage if user toggles experimental DXGI Present (reasoned) | Med | M |
| 10 | **G7-10** | Reject Special K / RTSS Reflex / LatencyFleX / `libxell.dll`; log injector conflicts | Avoids SDL3/RenderPearl hook crashes, EULA issues, & QA false positives | Very Low | S |

---

## Safe to Make Async

- **NvAPI DRS profile check & write (`G7-05`):** Can run asynchronously in `TheLadsLauncher` *before* spawning `javaw.exe` (or on a startup background thread before `GlBackend.loadLibrary()` completes), as long as it finishes before OpenGL context creation.
- **Battery / AC power polling for Boost (`G7-07`):** Querying Windows power status (`GetSystemPowerStatus` / existing `DynamicBatteryChecks`) to auto-toggle `lowLatencyBoost` between AC (`true`) and battery (`false`) should run on a periodic background worker, publishing a `volatile boolean` read by the render thread.
- **Debug overlay / `InputProbe26` log formatting (`G7-08`):** After the render thread copies the 64-entry `VkLatencyTimingsFrameReportNV` numbers, all percentile sorting, formatting, and file/telemetry logging can run off-thread.
- **Cannot go async (must stay on render thread):** `vkLatencySleepNV` + `vkWaitSemaphores`, `SDLEventHandler.pollEvents()`, `vkSetLatencyMarkerNV` (`INPUT_SAMPLE` / `SIMULATION_*` / `RENDERSUBMIT_*` / `PRESENT_*`), `VkLatencySubmissionPresentIdNV` on `vkQueueSubmit2KHR`, `vkQueuePresentKHR`, and `CreateWaitableTimerExW` wait-for-frame-start.
