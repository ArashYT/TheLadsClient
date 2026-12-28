# W4: NVIDIA Reflex (On, On + Boost) on Minecraft 26.4

## Verdict

- **Yes, true Reflex is possible on 26.4, on the Vulkan backend.** Vulkan is what 26.4 tries first, and what our client uses whenever Iris is not loaded. The route is the driver extension `VK_NV_low_latency2`. LWJGL's binding for it (`NVLowLatency2`) is already in the game's `lwjgl-vulkan` jar. No DLL, no JNI, no FFM.
- **No on OpenGL.** NVIDIA has no Reflex API that takes a GL context. That covers 26.4 with shaders on (we force GL with Iris) and the 1.21.11, 1.21.1, 1.20.1 and 1.8.9 profiles (W4-13). Our `FramePacer` stays there.
- **Expect a smaller win than NVIDIA's marketing numbers.** We already ship a pacer that does much of the same job. The honest comparison is Reflex against our FramePacer, not against vanilla. Nobody has measured that yet.

### How this was checked

- Read: NVIDIA's Reflex SDK repo, Integration Guide PDF and licence, the NVAPI headers, Streamline docs, the Vulkan spec, the 26.4 client jar, LWJGL jars, the Iris 1.12.3+mc26.4 jar, our own source.
- **Line numbers are from my own Vineflower 1.11.2 decompile of 26.4.** The tree named in the brief (`C:\Users\Administrator\lads-qa-ab\mcsrc`) is not on this machine. Its line numbers may differ, so match on method names.
- **Nothing was built or run.** No claim here comes from a test on real hardware.
- `UNVERIFIED` marks anything I could not confirm in a primary source. Gains are reasoned unless a source is given.

---

## 1. Reflex SDK facts

### Versions and pieces

| Piece | State | Source |
|---|---|---|
| Reflex SDK | 1.8 (2025-02-06). Contains `Reflex_Vulkan` (`NvLowLatencyVk.h/.lib/.dll`), `Reflex_Stats/pclstats.h`, `Reflex_Verification` tools | https://github.com/NVIDIA-RTX/REFLEX |
| Streamline | 2.14.16 (2026-10-16), NVIDIA's wrapper that includes Reflex | https://github.com/NVIDIA-RTX/Streamline |
| NVAPI | MIT headers, `nvapi64.dll` comes with the driver | https://github.com/NVIDIA/nvapi |
| `VK_NV_low_latency2` | Revision 3 (2026-04-20). The current Vulkan route | https://docs.vulkan.org/refpages/latest/refpages/source/VK_NV_low_latency2.html |
| `VK_NV_low_latency` | Legacy, only there for the SDK's `NvLL_VK_*` DLL | same site |

Hardware per the guide: GeForce 900 series and up, driver 456.38+. That is the SDK minimum. The minimum driver for `VK_NV_low_latency2` is UNVERIFIED, so detect the extension and never check the driver version.

### Licence: may a mod ship the DLL?

- The licence supplement lists what may be redistributed: "the NVAPIs, .lib and .h files, Linux wrapper, and samples". **`NvLowLatencyVk.dll` is not named.**
- It also requires distribution inside your own application, NVIDIA systems only, NVIDIA Reflex attribution, and no mixing with open-source terms that would spread to the SDK.
- Reading: shipping the DLL is legally unclear. We do not need it, so do not ship it. (My reading, not legal advice.)
- `pclstats.h` is marked all rights reserved. Re-implement the event format, do not copy the file.
- "NVIDIA Reflex" is a trademark. Whether we may use the name in our UI without the SDK licence is UNVERIFIED.

### API map

| Job | D3D (NvAPI) | SDK DLL | Vulkan extension (use this) |
|---|---|---|---|
| Turn on | `NvAPI_D3D_SetSleepMode` | `NvLL_VK_InitLowLatencyDevice`, `NvLL_VK_SetSleepMode` | `vkSetLatencySleepModeNV` |
| Sleep | `NvAPI_D3D_Sleep` (blocks) | `NvLL_VK_Sleep` | `vkLatencySleepNV` (**returns at once**, then you wait on a timeline semaphore) |
| Markers | `NvAPI_D3D_SetLatencyMarker` | `NvLL_VK_SetLatencyMarker` | `vkSetLatencyMarkerNV` |
| Stats | `NvAPI_D3D_GetLatency` | `NvLL_VK_GetLatency` | `vkGetLatencyTimingsNV` |

NvAPI function IDs from the public headers: Initialize `0x0150e828`, D3D_SetSleepMode `0xac1ca9e0`, D3D_Sleep `0x852cd1d2`, D3D_SetLatencyMarker `0xd9984c05`, D3D_GetLatency `0x1a587f9c`, D3D_GetSleepStatus `0xaef96ca1`. All the D3D calls take a D3D device pointer.

### What the settings mean

- **`bLowLatencyMode` / `lowLatencyMode`**: the driver delays the start of the CPU frame so work arrives at the GPU just in time. Frames stop queueing up, and input is read later.
- **`bLowLatencyBoost` / `lowLatencyBoost`**: a hint to hold high GPU clocks even when the game is CPU bound. It costs power and heat and can cost some FPS. It does not make the game's CPU work faster. The guide says to set low latency mode with it. In the Vulkan spec, Boost still acts as a hint when low latency mode is off.
- **`minimumIntervalUs`**: an FPS cap inside the sleep (10000 = 100 FPS, 0 = none). It works with Reflex Off too. The driver uses the lowest active cap.
- **`bUseMarkersToOptimize`**: DirectX only, and only has effect with Boost. `VK_NV_low_latency2` has no such field.

### Markers

| Marker | Vulkan | NvAPI |
|---|---|---|
| SIMULATION_START / END | 0 / 1 | 0 / 1 |
| RENDERSUBMIT_START / END | 2 / 3 | 2 / 3 |
| PRESENT_START / END | 4 / 5 | 4 / 5 |
| INPUT_SAMPLE (deprecated in the guide) | 6 | 6 |
| TRIGGER_FLASH | 7 | 7 |
| PC_LATENCY_PING | **does not exist** | 8 |
| Out-of-band markers | 8 to 11 | 9 to 12 |

**The numbers differ from 8 up.** Never share one enum between Vulkan and the PCL stats events.

### Rules that are easy to break

- Sleep **exactly once between two presents**. The guide warns that sleeping twice has a huge FPS impact.
- The frame ID in the markers must be the same for one frame and must go up. The spec says it is *not related* to `VkPresentIdKHR`. The present-id extension only has to be enabled as a dependency.
- The spec says correct frame attribution is required for the latency reduction. Its implicit rules cover a simple renderer: a present belongs to the last PRESENT_START, and submits since the last present belong to that frame. `VkLatencySubmissionPresentIdNV` is not needed.
- Keep sending markers when the setting is Off. Set sleep mode only when it changes, and again after every swapchain creation.

### Stats, analyzer, overlay

- `vkGetLatencyTimingsNV` returns per-frame times in microseconds: input, simulation, submit, present, driver, OS queue, GPU start and end.
- PCL stats is an ETW provider, `PCLStatsTraceLoggingProvider`, GUID `{0d216f06-82a6-4d49-bc4f-8f38ae56efab}`. While a tool listens, the provider posts the registered window message `PC_Latency_Stats_Ping` every 100 to 300 ms. The app answers with the PC_LATENCY_PING event (8). This works on all GPU vendors.
- TRIGGER_FLASH is sent on left click. The driver decides whether to draw the flash for Reflex Analyzer monitors.

### Reflex 2 / Frame Warp

Launched 2026-12-09 in one game, THE FINALS, for all RTX GPUs. NVIDIA says a public SDK is coming and gives no date. Not buildable today. The GTX 1660 Ti is not RTX, so it is out in any case. Sources: https://www.guru3d.com/story/nvidia-reflex-2-launches-across-all-rtx-gpus-with-frame-warp/ , https://www.techspot.com/news/114915-nvidia-reflex-2-finally-here-improving-latency-all.html

---

## 2. OpenGL, and what 26.4 really renders with

### Backends in 26.4

- `PreferredGraphicsApi.getBackendsToTry()` (32-40): Default and Vulkan try Vulkan, then GL. OpenGL tries GL, then Vulkan. Mojang says the same: https://www.minecraft.net/en-us/article/minecraft-26-4-snapshot-1
- Changed in Video Settings, needs a restart.
- **Optional DXGI present**: `options.preferDXGIPresent.experimental` (`Options.java`:165-174), default **off**, needs a restart. Vulkan still renders. The frame is then copied to a D3D12 texture and presented through DXGI (`D3D12GpuSurface.java`). There is no Vulkan swapchain in that mode, so `VK_NV_low_latency2` cannot apply (W4-10).

### Our client

- `feature/GraphicsCompatibility.java` picks Vulkan on first launch, or OpenGL if Iris is loaded. `mixin/GraphicsCompatibilityMixin.java` forces GL only while Iris is loaded.
- `gui/ShaderToggleScreen26.java` loads Iris only after the player turns shaders on.
- Result: **shaders off = Vulkan = Reflex possible. Shaders on = GL = FramePacer only.**

### GL-only ideas, judged

| Idea | Result |
|---|---|
| Driver "Prefer layered on DXGI swapchain" + D3D sleep | The driver owns that hidden D3D device and swapchain, and no documented call hands it to the app. NvAPI needs the device. Rejected. |
| Create our own hidden D3D or Vulkan device just to sleep | The driver would see a device with no real rendering or presents, so it has nothing to time. At best it is a frame limiter. Rejected (reasoned, UNVERIFIED on hardware). |
| Driver Ultra Low Latency through NvAPI DRS | See W4-12. Rejected. |
| Own pacing: fence wait before input | **Already shipped** as FramePacer. Correct answer for GL. |

### RTSS and Special K

- **RTSS** Reflex limiter: works for D3D11/D3D12 on NVIDIA by making the NvAPI sleep calls from its hooked present, and falls back to its async limiter elsewhere. Source is Blur Busters forum search text (https://forums.blurbusters.com/viewtopic.php?p=91537, page itself refused access), so UNVERIFIED. Async and front edge sync are timing choices of its own limiter, not Reflex.
- **Special K** loads as a proxy DLL (`dxgi`, `d3d11`, `OpenGL32`). Its Latent Sync places the tear line with VSync off, like scanline sync. I found no confirmation that it gives Reflex to a GL game (UNVERIFIED).

---

## 3. Existing work

| Project | What it shows |
|---|---|
| **Reflex AntiLag** mod, 2.1.6, 2026-12-25 (https://modrinth.com/mod/reflex-antilag, https://github.com/Tythee/Minecraft-Reflex) | Claims native `VK_NV_low_latency2` and `VK_AMD_anti_lag` on 26.2 to 26.4.1 through LWJGL with no DLL, with a software fallback for GL and Intel. Strong evidence the route works. **All Rights Reserved: never copy code.** Its open issue 26 is a crash on minimise with its Frame Warp. |
| **LatencyFleX** (https://github.com/ishitatsuyuki/LatencyFleX) | Estimates frame time in probe frames, with a smoothed average and a delay correction, and starts frames a little slower than the GPU. No benefit with VSync, adds jitter. Its README warns that hooking games can trip anti-cheat. |
| **Ixeris** | Moves event polling to another thread. Sleep placement must handle that. |
| **FramePacer** mod 1.2.1 (bundled) | FPS limiter only. Must be bypassed while Reflex owns the cap. |
| **Anti-Lag 2 SDK** (https://github.com/GPUOpen-LibrariesAndSDKs/AntiLag2-SDK) | DX11 and DX12, RX 5000+. No GL. Vulkan goes through `VK_AMD_anti_lag`. |
| **Intel XeLL** (https://github.com/intel/xess) | D3D12. I found no GL or Vulkan version (UNVERIFIED). |
| **low_latency_layer** (https://phoronix.com/news/low-latency-layer) | Linux layer that offers both Vulkan extensions on AMD and Intel. |
| Lunar, Badlion, Feather | No evidence of real Reflex found (UNVERIFIED). |
| Bedrock / RTX | Only a player feature request found, no official support (UNVERIFIED). |

---

## 4. Java integration

| Route | When | Cost |
|---|---|---|
| **LWJGL `NVLowLatency2`, `AMDAntiLag`** | Vulkan swapchain (the default) | None: already on the classpath |
| FFM to `nvapi64.dll` (`nvapi_QueryInterface(id)`) | Only the DXGI present mode, or DRS | Struct layouts by hand. 26.4 already launches with `--enable-native-access=ALL-UNNAMED` |
| FFM to `advapi32.dll` | ETW events for PCL stats | Hand-written TraceLogging metadata |
| JNI | Never | An extra native file to build and sign |

Handles, if ever needed: HWND comes from SDL (`SDL.window.win32.hwnd`, as in `D3D12GpuSurface.java`:265). 26.4 uses SDL3, not GLFW. HDC and HGLRC are of no use here because no Reflex call accepts them.

---

## 5. Where sleep and markers go in 26.4's loop

| Order | Vanilla step (`Minecraft.java`) | Reflex call |
|---|---|---|
| 1 | before `RenderSystem.pollEvents` (951) | `vkLatencySleepNV`, then `vkWaitSemaphores` |
| 2 | right after the wait | SIMULATION_START |
| 3 | `runTick`: tasks and packets 1241, ticks 1268, mouse 1305 | - |
| 4 | `acquireNextTexture` 1376, `update` 1404, `pick` 1406, `extract` 1409 | - |
| 5 | before `executePendingTasks` / `gameRenderer.render()` (1430-1432) | SIMULATION_END, RENDERSUBMIT_START |
| 6 | after `submit()` (1471) | RENDERSUBMIT_END |
| 7 | around `vkQueuePresentKHR` in `VulkanGpuSurface.present()` (511) | PRESENT_START, PRESENT_END |
| 8 | `FramerateLimiter.limitDisplayFPS` (1485-1487) | skip, cap goes in `minimumIntervalUs` |

- The guide wants network updates outside the simulation region. Vanilla handles packets inside `runTick`. Leaving them in only makes the reported simulation time longer. Do not reorder packet handling.
- **VSync off or G-SYNC**: Reflex can help. With VSync + G-SYNC + Reflex the driver caps FPS slightly below refresh, about `R - R*R/3600` (138 at 144 Hz). That formula is community knowledge, not official.
- **VSync on, no VRR, no frame generation**: Streamline's guide says **no reduction**.
- **CPU bound**: the same guide says **no reduction**, though Boost may help a little.
- **Iris**: GL, so not active (W4-11).

---

## 6. Anti-cheat and ban risk

- The design calls documented Vulkan functions from inside our own process. No DLL is injected, no function is hooked, and no input or packet is created.
- Known bad case: AMD Anti-Lag+ (2023) got CS2 players banned because the driver detoured engine DLL functions (https://www.tomshardware.com/news/counter-strike-2-check-amd-drivers-anti-lag-plus-prevent-bans). I found no such reports for Reflex. This is why the injector routes are rejected.
- Minecraft servers judge packets. Sleep moves the start of a frame by milliseconds and leaves tick count and catch-up to vanilla. The existing FPS limiter and VSync already move frame starts in the same way. **Never sleep between ticks or inside packet handling, and always bound the wait.**

---

## 7. Findings

### W4-01 Enable the extension when Vulkan starts
- Where: `VulkanFeatureSets#optionalFeatureSets()` (`VulkanFeatureSets.java`:64-75), read by `VulkanBackend#createDevice` (166-240).
- Problem: device extensions can only be enabled when the device is created. Vanilla does not ask for low latency.
- Fix: `@ModifyReturnValue`, adding a copy of the set with one more optional `FeatureSet`: extensions `VK_NV_low_latency2` + `VK_KHR_present_id`, feature `presentId`. Timeline semaphores are already required by vanilla. Afterwards test `enabledFeatureSet.contains(...)` and store one boolean. Kill switch `-Dlads.nvReflex=false` (`lads.reflex` is already used by FramePacer).
- Thread: render thread at startup, once.
- Already covered by: nobody in our bundle. The Reflex AntiLag mod does it, not bundled.
- Gain: none alone, needed by everything else.
- Risk: device creation fails on a broken driver. Vanilla treats the set as optional, but still keep a "failed last launch, skip it" marker. Iris also edits feature sets here, so use composable injectors only.
- Proof: log line with the extension state on RTX 4060 Ti, GTX 1660 Ti and an AMD or Intel PC. The last must start normally with it absent.
- Ports: 26.x versions with the Vulkan backend. Not GL profiles.

### W4-02 Create the swapchain in latency mode and set sleep mode
- Where: `VulkanGpuSurface#configure()` (`VulkanGpuSurface.java`:192-293), `vkCreateSwapchainKHR` at about 240.
- Problem: Reflex works per swapchain and must be requested when it is created.
- Fix: wrap the create call and put `VkSwapchainLatencyCreateInfoNV.latencyModeEnable(true)` on the front of `pNext`, keeping any existing chain. After success call `vkSetLatencySleepModeNV`. Repeat on every re-creation (resize, VSync change). Call again only when mode, Boost or cap changes. If it fails, turn Reflex off for the session and hand over to FramePacer.
- Thread: render thread.
- Already covered by: nobody.
- Gain: none alone.
- Risk: a stale swapchain handle after resize. Clear our handle before the old swapchain is destroyed. The struct must stay allocated until the create call returns.
- Proof: 50 resizes, fullscreen switches and VSync switches with Vulkan validation layers on, zero errors.
- Ports: as W4-01.

### W4-03 Sleep before input is read
- Where: `RenderSystem.pollEvents` call (`Minecraft.java`:951). We already hook its HEAD in `InputLatencyMixins26.java` through `InputLatency26.frameStart()`.
- Problem: when the GPU is the bottleneck, input is read early and then waits behind queued frames.
- Fix: in `frameStart()`, if Reflex is active call `vkLatencySleepNV` with our own timeline semaphore and a rising value, then `vkWaitSemaphores`. **Reflex replaces the FramePacer wait, never adds to it.** Keep a `sleptSincePresent` flag so a frame that never presents cannot cause a second sleep. Use a bounded wait (suggested 100 ms, and above the longest `minimumIntervalUs` in use). Several timeouts in a row turn Reflex off for the session.
- Thread: render thread. It must run on the thread that starts the frame. With Ixeris, polling may be on another thread, so check the thread as `InputLatency26` already does.
- Already covered by: partly by our own FramePacer, always on.
- Gain: over vanilla when GPU bound, likely large (Streamline's example shows 24-55 % lower PC latency, but with 2x frame generation). **Over our FramePacer: unknown, probably small to moderate.** Guess until measured.
- Risk: FPS loss. NVIDIA's own limit is 4 % for On. Skip when minimised or without a valid surface.
- Proof: section 9, GPU-bound scene, three arms.
- Ports: 26.x Vulkan.

### W4-04 Send the six markers with one frame ID
- Where: table in section 5. `Minecraft#renderFrame` (1346) and `VulkanGpuSurface#present()` (498-537).
- Problem: the driver needs to know which submits and presents belong to which frame. Wrong IDs remove the benefit without any error.
- Fix: one `long frameId`, raised once per frame that sleeps. Place the markers as in section 5. Send them in Off mode too. If a frame is abandoned after SIMULATION_START, never reuse its ID. Add TRIGGER_FLASH on left click only for analyzer owners.
- Thread: render thread. The spec allows marker calls from any thread, except while the swapchain is destroyed.
- Already covered by: nobody.
- Gain: required for W4-03 to work properly.
- Risk: low. Worst case is a missed marker. Reuse one struct per thread to avoid garbage.
- Proof: guide's sanity rule: GPU bound with Reflex On, average PC latency is 1.5 to 2.7 times average frame time. Below 1.5 means wrong IDs, above 2.7 means an integration fault.
- Ports: as W4-01.

### W4-05 Let Reflex own the FPS cap
- Where: `FramerateLimiter.limitDisplayFPS` call (`Minecraft.java`:1485-1487).
- Problem: two limiters in a row both wait, which adds latency and jitter.
- Fix: while Reflex is active, turn the current limit from `FramerateLimitTracker` into `minimumIntervalUs = 1_000_000 / fps` and skip the vanilla call. Keep all of vanilla's lower limits (menu 60, AFK 30 and 10, minimised 10). When no frame presents, use the vanilla limiter. Must also bypass the FramePacer mod's limiter: its injection points were not checked (UNVERIFIED).
- Thread: render thread.
- Already covered by: nobody. FramePacer mod 1.2.1 replaces the limiter, but does not feed Reflex.
- Gain: guess: steadier frame times with a cap, slightly lower latency.
- Risk: if the skip works but Reflex is not really sleeping, the FPS is uncapped. Tie both to the same boolean.
- Proof: caps of 60, 144 and 240: average FPS within 1 %, and 1 % lows no worse than vanilla's limiter.
- Ports: as W4-01.

### W4-06 Setting: Off, On, On + Boost
- Where: `modules/LowLatencyModule.java` ("Low Latency").
- Problem: players need one clear choice, and must see when it cannot work.
- Fix: one three-way setting. Suggested default: On (as NVIDIA's checklist asks) once section 9 passes. Boost is never the default because it costs power, heat and possibly FPS, above all on a laptop. Show the reason when it is unavailable: "needs an NVIDIA GPU", "turn off shaders", "turn off DXGI present". The module is off by default today while pacing always runs, so the new setting must work without the module being enabled.
- Thread: main thread for UI. The change is applied at the start of the next frame.
- Already covered by: nobody.
- Gain: Boost: guess, small, only when CPU bound with the GPU clocking down. Minecraft is often CPU bound, so it may show here more than in most games.
- Risk: naming. "NVIDIA Reflex" as a label without the SDK licence is UNVERIFIED.
- Proof: with Boost, GPU clock stays high in a CPU-bound scene (`nvidia-smi --query-gpu=clocks.gr,power.draw`).
- Ports: UI only on 26.x. Other profiles show plain Low Latency.

### W4-07 One owner for frame pacing, with clean fallback
- Where: `common/.../core/perf/FramePacer.java`, `v26_4/.../v26_2/input/InputLatency26.java`.
- Problem: Reflex, Anti-Lag 2, FramePacer and outside mods must never wait in the same frame.
- Fix: choose one at surface creation: native Reflex, else native Anti-Lag 2, else FramePacer. Keep the stand-down for mods `reflex`, `reflexantilag`, `reflex_antilag`, `antilag`, and extend it to the native route. Re-choose after surface re-creation or a failure. Log the owner once.
- Thread: render thread.
- Already covered by: our own stand-down list, for FramePacer only.
- Gain: avoids double waits. Also skips the FramePacer fence, which costs 4-6 % at very high FPS according to our code comment.
- Risk: low.
- Proof: start with and without the Reflex AntiLag mod. Exactly one owner in the log, FPS within noise.
- Ports: selection logic in common, native owners only on 26.x Vulkan.

### W4-08 PC latency events for FrameView and PresentMon
- Where: new class, plus `SDLSystem.SDL_SetWindowsMessageHook` (present in `lwjgl-sdl` 3.4.3).
- Problem: PresentMon's `MsPCLatency` needs the game to send PC Latency events. Without them our main proof number is missing.
- Fix: write the TraceLogging provider from section 1 through FFM to `advapi32` (`EventRegister`, `EventSetInformation`, `EventWriteTransfer`). Send the same marker points, and answer the ping message with event 8. Send only while a listener is attached.
- Thread: message hook on the thread that pumps SDL, events from any thread.
- Already covered by: nobody in our bundle.
- Gain: no speed. Gives the standard measurement on every GPU, also for FramePacer.
- Risk: hand-written event metadata is fiddly. SDL allows a single message hook, so chain any existing one. Do not copy `pclstats.h`.
- Proof: `PrintPCL.exe` from the SDK prints values, and PresentMon with `--track_pc_latency` fills `MsPCLatency`.
- Ports: any Windows profile. Older ones use GLFW and need another way to see the message.

### W4-09 Built-in latency readout
- Where: `vkGetLatencyTimingsNV`, shown in our existing `LatencyMeter` / Debug Overlay.
- Problem: we cannot see whether Reflex works on a player's PC.
- Fix: once per second read the reports and show average simulation start to GPU end, plus GPU queue time. Write the same line to the QA log.
- Thread: render thread, 1 Hz, only while shown.
- Already covered by: `LatencyMeter` for FramePacer only.
- Gain: no speed. Cheap proof, and works without W4-08.
- Risk: low. Leaves out mouse and monitor delay, so do not call it click-to-photon.
- Proof: compare with PresentMon in the same run.
- Ports: as W4-01.

### W4-10 DXGI present mode: say no at first
- Where: `D3D12GpuSurface.java`, `present()` 739-751, private field `d3d12Device` (84).
- Problem: with the experimental DXGI option on there is no Vulkan swapchain, so W4-02 cannot work.
- Fix: phase 1: use FramePacer and show "turn off DXGI present". Later, only if players ask: `NvAPI_D3D_*` through FFM, with the device pointer from an accessor mixin.
- Thread: render thread.
- Already covered by: nobody. Reflex AntiLag's notes mention only Anti-Lag 2 in this mode.
- Gain: small audience, option is off by default.
- Risk: high for phase 2. The D3D12 device only copies and presents while Vulkan does the rendering, so the driver may misjudge GPU time (UNVERIFIED).
- Proof: phase 1: turn the option on, FramePacer becomes owner, no crash.
- Ports: 26.4. Other 26.x UNVERIFIED.

### W4-11 Retest Iris on Vulkan
- Where: `feature/GraphicsCompatibility.java#requiresOpenGl()`, `mixin/GraphicsCompatibilityMixin.java`.
- Problem: we force OpenGL whenever Iris is loaded. The Iris 1.12.3+mc26.4 jar contains `VulkanRenderBackend`, and `Iris` picks it when the backend is not GL. Our rule may be out of date, and it is what blocks Reflex with shaders.
- Fix: test the bundled Iris 1.12.5 with the GL rule switched off by a debug flag. If the main shader packs work, drop the rule or narrow it.
- Thread: none.
- Already covered by: Iris itself, if its Vulkan backend is complete (UNVERIFIED).
- Gain: could be the largest real win here. Shader players are the most GPU bound, which is where Reflex works. Also removes the restart when shaders are turned on.
- Risk: visual faults or crashes with some packs. Test before promising anything.
- Proof: 5 popular packs, Vulkan against GL: screenshots, FPS, 30 minutes without a crash.
- Ports: 26.4.

### W4-12 Rejected: Ultra Low Latency through the driver profile
- Where: NvAPI DRS. Known public IDs: `PRERENDERLIMIT_ID 0x007BA09E`, `OGL_CPL_PREFER_DXPRESENT_ID 0x20D690F8`.
- Problem: looks like an easy way to help GL.
- Fix: do not build it. NVIDIA's announcement limits Low Latency Mode to DX9 and DX11 (https://www.nvidia.com/en-gb/geforce/news/gamescom-2019-game-ready-driver). The public header has no ID for Ultra. One forum post claims an effect on GL (UNVERIFIED).
- Thread: none.
- Already covered by: FramePacer does the useful part.
- Gain: none on Vulkan, doubtful on GL.
- Risk: writes a lasting driver profile outside our app, which can affect other games started by the same `java.exe` / `javaw.exe`.
- Proof: not needed.
- Ports: none.

### W4-13 Older profiles keep FramePacer
- Where: 1.21.11, 1.21.1, 1.20.1, 1.8.9.
- Problem: they render with OpenGL, so there is no Reflex.
- Fix: none for Reflex. Keep FramePacer (it is wired up on all four, e.g. `v1_8_9/.../input/InputLatency189.java`). Label it Low Latency, never Reflex. A mod that swaps the renderer for Vulkan (such as VulkanMod) would be separate work.
- Thread: render thread.
- Already covered by: our FramePacer.
- Gain: none new.
- Risk: calling it Reflex would be false.
- Proof: PresentMon A/B with pacing on and off.
- Ports: this finding is the port answer.

### W4-14 AMD Anti-Lag 2 on the same hooks
- Where: `VK_AMD_anti_lag`, LWJGL class `AMDAntiLag`, same places as W4-01, 03 and 04.
- Problem: AMD players get nothing from W4-01 to 06.
- Fix: optional feature set with the `antiLag` feature. Call `vkAntiLagUpdateAMD` at the input stage before polling, and again before `vkQueuePresentKHR` with the same frame index. `maxFPS` carries the cap (0 = none). No swapchain change needed.
- Thread: render thread.
- Already covered by: FramePacer, as the fallback.
- Gain: unknown against FramePacer.
- Risk: low in code, but there is **no AMD test PC in the task's hardware list**. Ship it off by default until tested.
- Proof: AMD's Frame Latency Meter (https://github.com/GPUOpen-Tools/frame_latency_meter), on RX 5000 or newer.
- Ports: as W4-01.

---

## 8. Design options, ranked

| Rank | Option | Works for | Effort | Risk | Needs real hardware |
|---|---|---|---|---|---|
| 1 | **A: true Reflex**, `VK_NV_low_latency2` (W4-01 to 07, 09) | NVIDIA, 26.4 Vulkan, shaders off, DXGI present off | M | Low to medium | Everything: extension present, latency, FPS cost, Boost, resize |
| 2 | **C: own pacer**, already shipped as FramePacer | All GPUs, GL and Vulkan, most profiles | Done (S for the hand-over) | Low | A/B against A |
| 3 | **B: driver ULL through DRS** (W4-12) | DX9 and DX11 only by NVIDIA's own words | M | Medium, persistent driver change | Not worth testing |

**Build A, keep C as the fallback, drop B.**

Order:
1. W4-01, 02, 03, 04, 07 behind a flag, default Off, with W4-09 as the readout.
2. A/B on the RTX 4060 Ti. **If A does not beat FramePacer on latency, or costs more than 4 % FPS, stop and keep FramePacer.**
3. W4-05 and 06, then default On.
4. W4-11 (can run at any time, separately), then W4-08 and 14.

### Checks per PC

**RTX 4060 Ti desktop**
- Extension present, all three modes, VSync on and off, G-SYNC on and off if the monitor has it.
- Resize, minimise, alt-tab, fullscreen switch, 30-minute run. Minimise matters: a rival mod has an open crash there.

**GTX 1660 Ti laptop**
- Which GPU Vulkan picks, and whether the internal screen hangs off the Intel or AMD chip. NVIDIA's checklist says to test without MSHybrid, so results in hybrid mode may be poor or not valid.
- Boost on battery and on mains: heat, clocks, power.
- Extension support on this GPU and driver is UNVERIFIED.

---

## 9. Measurement plan

Tool: PresentMon 2.6.1 (https://github.com/GameTechDev/PresentMon).

| Metric | Needs our events? | Use |
|---|---|---|
| `MsPCLatency` | **Yes** (W4-08) | Headline number |
| `MsClickToPhotonLatency`, `MsAllInputToPhotonLatency` | No | Same idea, needs real input during the run |
| `MsUntilDisplayed`, `DisplayLatency` | No | Queueing after present |
| `MsCPUBusy`, `MsGPUBusy`, `MsGPULatency` | No | Shows whether the scene is CPU or GPU bound |

- **Arms**: (1) all pacing off, (2) FramePacer, (3) Reflex On, (4) On + Boost. Arm 2 against 3 decides whether this ships.
- **Scenes**: GPU bound (4K or high render scale, `MsGPUBusy` close to frame time) and CPU bound (low resolution, high render distance). Same world, spot, camera path and time of day. VSync off, no cap. A second pass with G-SYNC + VSync.
- **Runs**: 5 per arm, 60 s each, order shuffled, first 15 s dropped. Report median, 95th percentile, average FPS and 1 % lows.
- **NVIDIA's own check**: `ReflexTest.exe`, about 5 minutes. The HUD from `ReflexTestEnable.exe 1` needs driver 531.18+.
- **Independent check**: a high-speed phone video or an LDAT-type sensor on click to flash. All software numbers leave out part of the mouse and monitor delay.

**Believable results**
- GPU bound: PC latency falls to 1.5 to 2.7 times frame time. Clear gain over arm 1, small or moderate over arm 2.
- CPU bound: about no change for On. Boost: little, only if the GPU was clocking down.
- VSync on without VRR: no change.
- A large CPU-bound gain from On alone means the test is wrong.

---

## 10. Ranked top 10

| # | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | W4-03 sleep before input | High over vanilla when GPU bound, unknown over FramePacer | Medium | M |
| 2 | W4-04 markers and frame ID | Required for W4-03 | Low | S |
| 3 | W4-02 latency swapchain and sleep mode | Required | Medium | S |
| 4 | W4-01 enable extension | Required | Low | S |
| 5 | W4-07 one pacing owner | Avoids double waits | Low | S |
| 6 | W4-11 retest Iris on Vulkan | Could bring Reflex to shader players | Medium | M |
| 7 | W4-05 Reflex owns the FPS cap | Steadier capped play (guess) | Low | S |
| 8 | W4-09 latency readout | Proof, no speed | Low | S |
| 9 | W4-06 Off / On / Boost setting | Boost small, CPU bound only | Low | S |
| 10 | W4-08 PC latency events | Proof on all GPUs, no speed | Medium | M |

Not in the table: W4-14 (AMD, needs a test PC), W4-10 (small audience), W4-13 (no work), W4-12 (rejected).
