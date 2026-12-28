# C9: The 26.4 frame loop, and where a low-latency mode must hook

Nothing here was measured. Every gain is reasoned from the code or a guess, and says which.

Paths:
- Game: relative to `C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\` (decompiled, Mojang names). `Minecraft.java` = `net/minecraft/client/Minecraft.java`. `gl/` = `com/mojang/renderpearl/backend/opengl/`. `vk/` = `com/mojang/renderpearl/backend/vulkan/`.
- Ours: `v26/` = `TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2/`. `common/` = `TheLadsCore/common/src/main/java/com/thelads/core/`.
- `web-4-reflex.md` (W4) uses line numbers from another decompile. Use the ones here for this tree.

## Verdict

- 26.4 has two backends, **Vulkan (the default)** and **OpenGL 3.3**. Vulkan also has an optional D3D12/DXGI present path, off by default.
- Real Reflex On and On + Boost is feasible on Vulkan through `VK_NV_low_latency2`. All the hook points exist. It is not possible on OpenGL, where our own pacer stays.
- The game already sleeps in the right place for its FPS cap: after present, just before input is read.
- The waits in the wrong place are the ones for the GPU and the swapchain. They sit after input was read, so input gets older while they block. Our FramePacer already moves the GPU wait. Nobody moves the swapchain wait.
- Camera rotation is per frame. Clicks, movement and packets are per tick (20 Hz). That second part must stay as it is.

## 1. Exact frame order

All lines are `Minecraft.java` unless named. "Input age" says what a block at that step does to input that was already read.

| # | Line | Step | Can it block? | Input age / marker |
|---|---|---|---|---|
| 1 | 940-942 | Profiler scope, metrics tick, Tracy frame mark | no | |
| 2 | **943** | **`RenderSystem.pollEvents`**: drains SDL events (`com/mojang/blaze3d/systems/RenderSystem.java:153-158`) | no | **Reflex sleep goes just before this; SIMULATION_START just after the sleep** |
| 2a | | Mouse motion is added up (`MouseHandler.java:239-240`) | | |
| 2b | | Button or key: `KeyMapping.set` + `click` (`MouseHandler.java:138-140`, `KeyMapping.java:33-37`), queued for the next tick | | |
| 2c | | Wheel: slot changes at once (`MouseHandler.java:197`) | | |
| 3 | 1207-1213 | Pending resource reload, social presence tick | no | |
| 4 | 1214 | `deltaTracker.advanceGameTime(Util.getMillis())`: number of ticks and partial tick | no | position time is fixed here |
| 5 | 1219 | `packetProcessor.processQueuedPackets()` | CPU work | ages |
| 6 | 1221 | `runAllTasks()` | CPU work | ages |
| 7 | 1232-1238 | Up to 10 ticks | CPU work | ages |
| 7a | 1839 | `pick(1.0F)`: what the crosshair hits | | |
| 7b | **1849** | `handleKeybinds()`: attack 2013-2015, use 2017-2019, hold-use 2032-2034, `continueAttack` 2036 | | queued clicks used here |
| 7c | 1860 / 1865 | Entity tick, then `player.sendChanges()` | | movement packets |
| 7d | 1912 | `ServerboundClientTickEndPacket` | | |
| 8 | 1251 | Sound listener update, with last frame's camera | no | |
| 9 | **1253** | **`handleAccumulatedMovement()`**: mouse motion turns the player, **once per frame, after the ticks** | no | last use of mouse motion |
| 10 | 1258, 1288-1305 | `renderFrame`; fullscreen change, surface reconfigure (`enableVsync` read 1291-1293) | only on a change | |
| 11 | **1309** | **`windowSurface.acquireNextTexture()`** | **Vulkan: yes, up to 5 s** (`vk/VulkanGpuSurface.java:324`). GL: never (`gl/GlSurface.java:50-54`) | **ages: input, ticks and mouse are already used** |
| 12 | 1332-1339 | GUI update, `level.update`, camera (`gameRenderer.update` 1337), `pick(partial)` | CPU work | camera fixed at 1337 |
| 13 | 1342 | `gameRenderer.extract` | CPU work | SIMULATION_END after this |
| 14 | 1347-1359 | Pending GPU tasks, world + GUI render, blit | CPU work | RENDERSUBMIT_START before 1347 |
| 15 | **1374** | **`createCommandEncoder().submit()`** | **yes: waits until the previous frame's GPU work is done** (`gl/GlCommandEncoder.java:84`, `vk/VulkanCommandEncoder.java:322`) | **ages: this frame cannot be presented until the wait ends**; RENDERSUBMIT_END after it |
| 16 | **1377** | `windowSurface.present()` | GL + vsync: `SDL_GL_SwapWindow` may block (`gl/GlSurface.java:62-64`). Vulkan: `vkQueuePresentKHR` (`vk/VulkanGpuSurface.java:522`) | PRESENT_START / PRESENT_END around the present call |
| 17 | 1385-1386 | Dynamic uniform reset, `levelRenderer.endFrame()` | no | |
| 18 | **1387-1391** | **FPS limiter, only if the limit is under 260** | sleeps | good spot: next step is the poll at 943 |
| 19 | 1394-1407 | FPS counters | no | |

**The limiter.** `net/minecraft/client/FramerateLimiter.java:18-46` parks for the remaining time minus its average overshoot minus 500 us, then spins with `Thread.onSpinWait()`. `com/mojang/blaze3d/platform/FramerateLimitTracker.java:29-37` lowers the limit: minimised 10, away over 600 s 10, away over 60 s 30, menu 60.

**Vsync.** GL only sets interval 1 or 0 (`gl/GlSurface.java:37-42`). Vulkan uses FIFO with vsync, otherwise the first available of IMMEDIATE, MAILBOX, FIFO (`com/mojang/renderpearl/api/device/GpuSurface.java:42-55`).

**`Thread.yield`.** Only in `BlockableEventLoop.managedBlock` (137-153). The normal frame loop does not call it.

### What we add to this order

| Where | Ours | File |
|---|---|---|
| Before 943 | FramePacer waits for the previous frame's GPU fence, then for a computed wake time | `v26/input/mixin/InputLatencyMixins26.java:27-33`, `common/.../perf/FramePacer.java:69-104` |
| Before 1374 | Creates the fence and times the CPU part | same file 37-40, `v26/input/InputLatency26.java:87-104` |
| After 1377 | Present time for the meter | same file 42-45 |
| Around 1258 | Dynamic FPS can skip `renderFrame` completely, then limits to 15 | `v26/feature/dynamicfps/mixin/MinecraftMixin.java:44-52` |
| Limit at 1341 | Dynamic FPS replaces vanilla's limit logic | `v26/feature/dynamicfps/mixin/FramerateLimitTrackerMixin.java:37-54` |
| Around the world render | Render scale wraps `GameRenderer.render` | `v26/mixin/RenderScaleMixin.java:31-50` |
| Outside the loop | Fast Quit calls `pumpEvents` and `renderFrame(false)` itself, without `pollEvents` | `v26/feature/fastquit/mixin/MinecraftFastQuitMixin.java:29-32` |

`Late Input Poll` is on by default (`common/.../modules/InputOptimizerModule.java:22-28`), so the FramePacer is active for normal players.

### Input to photon

| Input | Applied | Delay before the picture can change |
|---|---|---|
| Mouse look | Per frame (1253) | Steps 3-16, then scan-out. No tick delay: `Entity.turn` also moves the old rotation (`Entity.java:496-508`), so nothing interpolates it |
| Attack, use, drop, swap | Next tick (1849) | 0-50 ms, 25 ms average, plus the frame |
| Hotbar key | Next tick (1951-1963); at once with our Instant Hotbar (`v26/qol/mixin/InstantHotbarMixin26.java`) | as above, or the frame only |
| Hotbar wheel | At once (`MouseHandler.java:197`) | the frame only |
| Walk, jump | Next tick, position then interpolated between ticks | up to about 100 ms until fully seen |

**A vanilla quirk to leave alone.** If a click and mouse motion arrive in the same poll, the tick at 1232-1238 uses the click before the motion is applied at 1253. The aim for that click can be one frame old. Fixing it would change the yaw and hit choice that the server sees.

**Can be improved on the client only:** where waits happen, queue depth, present mode, partial-tick precision, pacing.

**Would change packets, so do not do it:** see C9-15.

## 2. Backends and Reflex options

| | OpenGL | Vulkan (default) | Vulkan + DXGI present |
|---|---|---|---|
| Chosen by | `PreferredGraphicsApi.java:36-44`, loop at `Minecraft.java:470-514` | same; DEFAULT and VULKAN both try Vulkan first | `preferDXGIPresent`, default false (`Options.java:155-157`), `Minecraft.java:546-548` |
| Our first launch | Forced when `requiresOpenGl()` (`v26/mixin/GraphicsCompatibilityMixin.java:19`) | `v26/feature/GraphicsCompatibility.java:8` | never set by us |
| Present | `SDL_GL_SwapWindow`, `gl/GlSurface.java:62-64` | `vkQueuePresentKHR`, `vk/VulkanGpuSurface.java:522`, no pNext | `vk/D3D12GpuSurface.java:719-731`, plus one full-frame copy (704-714) |
| Images | driver decides | at least 3 (`vk/VulkanGpuSurface.java:235`) | 3, flip-discard (401-403) |
| Frames in flight | 2 (`gl/GlCommandEncoder.java:44`) | 2 (`vk/VulkanCommandEncoder.java:55`) | 2, plus `setMaximumLatency(2)` (408) |
| GPU wait | `glClientWaitSync` 107, called from `submit` 84 | `vkWaitSemaphores` 864, called from `submit` 322 | same as Vulkan |

`glFinish` appears only in the shutdown path (`gl/GlTransientMemory.java:266`). I found no WGL or NV-only GL use. The LWJGL version is not in `version.json`, so I could not confirm it (W4 says `lwjgl-sdl` 3.4.3).

| Option | Verdict | Reason from the code |
|---|---|---|
| **(a) Vulkan + `VK_NV_low_latency2`** | **Feasible, effort M. Recommended** | Vulkan is the default. The optional-extension list, the device pNext chain, swapchain creation and present are all plain Java we can reach by mixin (C9-01). Not for GL players, so not for players whose setup needs OpenGL, such as Iris |
| **(b) OpenGL with our own pacer** | **Already shipped** | FramePacer does the "sleep before input, one frame in flight" half of Reflex. No Boost, no NVIDIA overlay numbers. Only refinements are left (C9-02, C9-06) |
| **(c) NvAPI driver profile for `javaw.exe` from the launcher** | **Callable, not recommended** | W4: NVIDIA documents Ultra Low Latency for DX9 and DX11 only. "Maximum performance" power mode could imitate Boost, but it is a lasting driver change that hits every Java program using that profile. Effect here UNVERIFIED |
| **(d) OpenGL through a DXGI swapchain (`WGL_NV_DX_interop2`)** | **Hard, not recommended** | `gl/GlSurface.java` knows only SDL swap. The DXGI code is Vulkan-only and shares a Vulkan semaphore (`vk/D3D12GpuSurface.java:290-315`). It would need a new surface class, a D3D device and per-frame lock/unlock, and adds a copy |
| (e) Vulkan + DXGI present + NvAPI D3D Reflex | Hard, later | Needs `NvAPI_D3D_*` calls on the game's own D3D12 device, and this path already copies one extra frame. `VK_NV_low_latency2` works on a Vulkan swapchain, which this path does not have |

## 3. Findings, ranked

### C9-01 Real Reflex On / On + Boost on the Vulkan backend
- Where:
  - Extension: `VulkanFeatureSets.optionalFeatureSets` (`vk/VulkanFeatureSets.java:67-78`), used by `vk/VulkanBackend.java:180-191`; device chain 534-594
  - Swapchain: `vkCreateSwapchainKHR` (`vk/VulkanGpuSurface.java:247`, handle 248)
  - Submit: `vkQueueSubmit2KHR` (`vk/VulkanQueue.java:156`)
  - Present: `vk/VulkanGpuSurface.java:522`
  - Sleep: just before `Minecraft.java:943`
- Problem: the driver never learns when a frame starts, so it cannot hold the CPU back to just-in-time or raise clocks (Boost). Our pacer sees only fences, not the present queue.
- Fix:
  1. Add an optional feature set with `VK_NV_low_latency2` and `VK_KHR_present_id`.
  2. Chain `VkSwapchainLatencyCreateInfoNV` into 247. Call `vkSetLatencySleepModeNV` after 248, and again after every reconfigure (`configure` destroys the old swapchain first, line 200).
  3. Before 943: `vkLatencySleepNV`, then wait on its semaphore. Reuse the existing hook at `InputLatencyMixins26.java:27-33`.
  4. Markers per section 1. Present ID in the present pNext, same ID in the markers.
  5. The FPS cap goes into `minimumIntervalUs`; skip the limiter at 1387-1391 while Reflex is active.
  6. Kill switch `-Dlads.nvReflex=false` (W4: `lads.reflex` is taken).
- Thread: main. The sleep must be on the thread that reads input. Waiting with a timeout is needed so a driver fault cannot hang the game.
- Already covered by: nobody. FramePacer covers part of the effect.
- Gain: clear when GPU-bound without our pacer; smaller on top of it. Boost helps mostly when CPU-bound. Vsync without VRR: none (W4). Reasoned.
- Risk:
  - No packet change, but frame rate can change, and see C9-05 for double sleeping.
  - Frames without a present (Dynamic FPS skip, Fast Quit, minimised, failed acquire) must not leave a half-open marker sequence.
  - Whether Sodium or another mod also changes device creation is UNVERIFIED.
- Proof: PresentMon / FrameView PC latency, GPU-bound scene and CPU-bound scene, Off / FramePacer / On / Boost.
- Ports: only versions with the renderpearl Vulkan backend. Others keep FramePacer.

### C9-02 Wait for the swapchain image before reading input
- Where: `Minecraft.java:1309`; `vk/VulkanGpuSurface.java:308-359` (acquire 324)
- Problem: with vsync, or a full present queue, Vulkan blocks here. Input (943), partial tick (1214) and mouse (1253) are already taken, so the picture ages by the whole block. FramePacer waits for the GPU fence, not for a free image.
- Fix: acquire right after present or just before 943, and let `renderFrame` use the image it already has. These guards need handling:
  - 1281 skips the whole frame when the surface is already acquired
  - `frontend/FrontendGpuSurface.java:72-79` throws on a second acquire, and 40-43 throws on configure while acquired
  - a reconfigure at 1289-1305 must release first
  - Dynamic FPS skipped frames and Fast Quit frames
  
  A simpler version: leave the acquire where it is, measure its block time, and add that time to the pacer's sleep for the next frame.
- Thread: main.
- Already covered by: nobody. Reflex (C9-01) or a cap under refresh (C9-03) should make it mostly unnecessary.
- Gain: up to about one refresh interval with vsync at full queue (16.7 ms at 60 Hz, 6.9 ms at 144 Hz). About zero without vsync. Reasoned.
- Risk: medium. Holding an image early can stall resize or minimise. The simpler version avoids that.
- Proof: log the time inside 324 with vsync on; then click-to-photon or PresentMon latency.
- Ports: Vulkan versions only.

### C9-03 Automatic cap just under the refresh rate
- Where: `Options.java:124-131` (cap in steps of 10), `Minecraft.java:1341`, `v26/feature/dynamicfps/mixin/FramerateLimitTrackerMixin.java:37-54`
- Problem: with vsync and spare GPU power, the present queue stays full. That is the largest avoidable delay in the loop, and the slider cannot select 141 on a 144 Hz screen.
- Fix: a "cap below refresh" setting for VRR screens: refresh minus about 3 %, applied in our limit mixin and shared with the pacer. With C9-01 active, leave it to the driver.
- Thread: main.
- Already covered by: nobody in our code. The FramePacer 1.2.1 mod: UNVERIFIED.
- Gain: one to two refresh intervals on VRR + vsync. Reasoned, and common esports advice.
- Risk: on a fixed-refresh screen, a cap under refresh gives a regular repeated frame. So only offer it for VRR, or as an option. VRR detection is UNVERIFIED.
- Proof: PresentMon latency at refresh cap vs refresh minus 3 %, with frame-time variance.
- Ports: all versions.

### C9-04 GL texture transfers query errors twice each
- Where: `gl/GlCommandEncoder.java:310` + 327 (`writeToTexture`), 349 + 381, 400 + 411, 430 + 461. Also on creation: `gl/GlDevice.java:240`/279, 302/304, 318/321
- Problem: each upload or copy clears errors (`clearGlErrors`, a `glGetError` loop) and then checks again. With a threaded GL driver, an error query can force the game thread to wait for the driver thread. There is no debug-only condition around the one I read (322-330).
- Fix: skip clear + check for transfers unless a debug property is set. Keep the checks in `createTexture` and `createBuffer`, because out-of-memory is reported there.
- Thread: main.
- Already covered by: nobody known. Sodium UNVERIFIED.
- Gain: unknown. Depends on how many transfers run per frame (animated sprites, lightmap, glyphs), which I did not count. Guess: small on average, visible in upload bursts.
- Risk: a real GL error would go unnoticed at that place. Low.
- Proof: count calls per frame first. Then GL A/B with threaded optimisation on, in an animation-heavy scene.
- Ports: versions with this encoder; older code not read.

### C9-05 Exactly one sleeper per frame
- Where: vanilla limiter `Minecraft.java:1387-1391`; our pacer `common/.../perf/FramePacer.java:69-104`; Dynamic FPS limit `v26/feature/dynamicfps/mixin/MinecraftMixin.java:44-52`; the separate FramePacer 1.2.1 mod
- Problem: these can all sleep in one frame. Adding a Reflex sleep makes one more. Two pacers that each measure the frame can push each other and lower FPS.
- Fix: one owner object with a fixed order: Reflex, else our pacer, else the vanilla limiter. Background and menu limits stay in Dynamic FPS. Reset the owner's history after a skipped frame.
- Thread: main.
- Already covered by: partly. Our pacer steps aside under 800 us (`InputLatency26.java:122-132`).
- Gain: prevents a loss; needed for C9-01. Reasoned.
- Risk: low. What the FramePacer 1.2.1 mod does in this loop is UNVERIFIED (jar not opened).
- Proof: log total sleep per frame by owner; assert at most one owner is above 0.
- Ports: all versions with our pacer.

### C9-06 Stop burning a core while the pacer waits for the GPU
- Where: `common/.../perf/PreciseWait.java:49-53` (yield-spin on the fence), 54-59 (park, then a 300 us to 3 ms spin)
- Problem: when GPU-bound, the game thread spins for up to a whole GPU frame. On laptops that costs heat and shared power budget, and it takes a core from chunk workers.
- Fix: block in the driver with short timeouts, the way vanilla already waits (`glClientWaitSync` in `gl/GlCommandEncoder.java:107`, `vkWaitSemaphores` in `vk/VulkanCommandEncoder.java:864`), then spin only for the last part. Use a high-resolution waitable timer for the timed part.
- Thread: main. The GL wait needs the context thread.
- Already covered by: Reflex replaces it on NVIDIA + Vulkan.
- Gain: up to one core while GPU-bound; some FPS on power-limited laptops. Reasoned.
- Risk: a late wake-up costs latency. Whether each driver's wait really sleeps is UNVERIFIED.
- Proof: process CPU %, package power, FPS and latency, spin vs block, on the Legion laptop.
- Ports: all versions with our pacer.

### C9-07 Smooth partial ticks: nanoseconds instead of whole milliseconds
- Where: `DeltaTracker.Timer.advanceGameTime` (61-68), partial tick 109-115; callers `Minecraft.java:1214`, 1319
- Problem: the clock is cut to whole milliseconds although the source is `SDL_GetTicksNS` (`RenderSystem.java:191-208`). At 300 FPS a frame is 3.33 ms, but the game sees 3, 3 or 4 ms. Moving objects and the player's own position advance in uneven steps. Above 1000 FPS some frames do not move at all.
- Fix: keep the millisecond counter that decides ticks exactly as it is. Add a separate nanosecond remainder that only the render partial tick reads, clamped to 0..1.
- Thread: main.
- Already covered by: nobody known.
- Gain: smoothness, not FPS. Error goes from up to 1 ms per frame to about zero. Reasoned.
- Risk:
  - Tick count and tick time must stay identical, or packet timing changes.
  - Mods that read the partial tick see finer values.
  - `pick(partial)` at 1339 uses it, but the tick runs its own `pick(1.0F)` at 1839 before clicks. Whether any packet depends on the 1339 result is UNVERIFIED; check before shipping.
- Proof: strafe at constant speed at 300+ FPS; variance of camera movement per real frame time.
- Ports: likely all versions; not checked.

### C9-08 DXGI present mode has a loose latency setting
- Where: `vk/D3D12GpuSurface.java:405` (flags), 408 (`setMaximumLatency(2)`, result ignored); `com/mojang/renderpearl/util/dx/dxgi/DXGISwapchain3.java:70-84`
- Problem: `waitHandle()` exists, but nothing calls it, and the swapchain is created without the waitable flag (64). From memory, `SetMaximumFrameLatency` on the swapchain fails without that flag, so the "2" may do nothing: UNVERIFIED.
- Fix: for this mode, set flag 64 and latency 1, and wait on `waitHandle()` before 943. Flags must be the same in any resize call.
- Thread: main.
- Already covered by: nobody.
- Gain: up to one or two frames, only for players who turn this experimental option on. Reasoned.
- Risk: medium effort for few users. W4 also says no to this mode at first.
- Proof: log the returned HRESULT; then PresentMon latency.
- Ports: 26.4 only, as far as checked.

### C9-09 Check whether borderless blocks direct flip
- Where: `v26/mixin/BorderlessWindowMixin.java:7-9`, 23-37, 32-33
- Problem: our borderless window is one pixel wider than the display so it is never promoted to exclusive mode. The same trick may keep Windows from using independent flip, and then the desktop compositor adds up to a frame.
- Fix: first measure. If confirmed, offer "Low latency fullscreen" with an exact-size window, keeping today's mode as the default for fast alt-tab.
- Thread: none, window setup only.
- Already covered by: nobody.
- Gain: up to one refresh interval if confirmed. Present mode UNVERIFIED.
- Risk: brings back the problem the +1 solved (black flash or slow alt-tab). Keep it optional.
- Proof: PresentMon "PresentMode" column: composed vs independent flip, both sizes, both backends.
- Ports: every version with our borderless mixin.

### C9-10 Offer tear-instead-of-stutter vsync
- Where: `gl/GlSurface.java:37-42`; `api/device/GpuSurface.java:42-55`
- Problem: a frame that is slightly late with vsync waits a full refresh. GL has interval -1 and Vulkan has FIFO_RELAXED for this; the game never picks either.
- Fix: third vsync choice "Adaptive": GL interval -1 with fallback to 1, Vulkan FIFO_RELAXED if supported.
- Thread: main.
- Already covered by: nobody known.
- Gain: avoids one-refresh spikes when just under refresh. No help with a full queue. Reasoned.
- Risk: some tearing by design. Low.
- Proof: frame-time 99th percentile at 55-60 FPS on a 60 Hz screen.
- Ports: GL part everywhere, Vulkan part 26.4.

### C9-11 Keep the FPS cap on a steady beat
- Where: `FramerateLimiter.java:45` (`lastFrameTime = nanoTime()`)
- Problem: the next target counts from when the sleep really ended. Each late wake-up shifts every later frame, so the average is slightly below the cap and the beat drifts.
- Fix: next target = previous target + interval; restart from now if more than one interval late.
- Thread: main.
- Already covered by: Reflex or our pacer when they own the cap. The FramePacer 1.2.1 mod: UNVERIFIED.
- Gain: small, steadier pacing. The limiter already corrects for average overshoot (18-46). Reasoned.
- Risk: very low.
- Proof: standard deviation of present intervals at cap 120.
- Ports: vanilla limiter differs by version; not checked.

### C9-12 Connection tuning is not gated and can be seen on the wire
- Where: `common/.../perf/ConnectionTuning.java:8-16`; `v26/mixin/ConnectionActivityMixin.java:28-41`; vanilla `net/minecraft/network/Connection.java:449`
- Problem: it sets TCP_NODELAY, which vanilla already sets at 449, and an IP type-of-service of 0x10. The comment says the server can see nothing, but that value is in the IP header of each packet. It checks only `lads.connTuning`, not `HypixelSafetyManager`.
- Fix: remove the type-of-service part, or gate it like FlushBatching. Remove the duplicate NODELAY.
- Thread: Netty.
- Already covered by: vanilla, for NODELAY.
- Gain: none in speed. It closes a small anti-ban gap.
- Risk: none. Whether Windows really sends the value is UNVERIFIED (it often ignores it).
- Proof: one packet capture before and after.
- Ports: all versions with this mixin.

### C9-13 Late mouse read just before the camera (gate or skip)
- Where: between `Minecraft.java:1309` and 1337
- Problem: motion that arrives during ticks and the acquire block waits for the next frame.
- Fix: a second poll for mouse motion only, then `handleAccumulatedMovement()` before 1337. Buttons and keys stay queued.
- Thread: main.
- Already covered by: nobody.
- Gain: the time of steps 3-11. Usually under 1 ms, more on tick frames. Reasoned.
- Risk: **touches the network indirectly.** The next rotation packet would hold a slightly newer yaw, and relative order of motion and clicks can change. Values stay what a human did, but it is not vanilla. Must be gated by `HypixelSafetyManager`, off on unknown servers. My advice: skip it while C9-01 and C9-02 are open.
- Proof: replay the same input log and compare the outgoing packet list.
- Ports: all.

### C9-14 Small per-frame leftovers
- Where:
  - `GameRenderer.preparePostEffects` (522-551): new `HashSet` and two lists each frame, usually empty
  - `SDLEventHandler.java:37-94`: one native event buffer allocated per poll
  - `MouseHandler.java:351-353`: sensitivity recomputed each frame
  - `Minecraft.java:1213`: social presence tick each frame
  - `Minecraft.java:1404`: `timerQuery.get()` each frame, only a sum of 3 longs
- Problem: tiny waste.
- Fix: return early in `preparePostEffects` when there are no effects. Leave the rest.
- Thread: main.
- Already covered by: nobody known.
- Gain: a few hundred bytes and well under 0.01 ms per frame. Guess.
- Risk: none. Low value; do it only if someone is in that file anyway.
- Proof: allocation profile.
- Ports: not checked.

### C9-15 Do not do these
They reduce delay on paper, but change what or when the client sends:

| Idea | Vanilla code | Why not |
|---|---|---|
| Attack or use between ticks | 1849, 2013-2036 | Packet outside the tick pattern |
| Apply mouse motion before the ticks | 1253 before 1232 | Changes yaw in packets and hit choice |
| Send movement more often | 1865 | Changes packet rate |
| Shorten `rightClickDelay` | 1753, 2032-2034 | Fast place, bannable |
| Poll for clicks between ticks of one frame | 1232-1238 | Spreads clicks differently from vanilla |

Our Offhand Key is gated (`common/.../client/HypixelSafetyManager.java:446`). Instant Hotbar changes the slot between ticks like the vanilla wheel does (`MouseHandler.java:197`); it has no entry in `HypixelSafetyManager`, so decide whether it needs one.

## 4. Network path: does flush batching delay packets?

- Vanilla: `Connection.send` 279-294, hop to the Netty thread 305-312, `writeAndFlush` for each packet 314-323. One extra flush per tick 352-363. TCP_NODELAY on at 449.
- Ours: `ConnectionActivityMixin.java:44-55` adds Netty's `FlushConsolidationHandler(256, true)`, skipped for the local (singleplayer) channel.
- **Can it delay a packet? Yes, briefly.** A flush can wait until the Netty thread ends its current pass. There is no timer and no tick-sized wait. Normally that is microseconds; it could reach milliseconds while a large burst, such as join chunks, is being read.
- **Can a server see it?** Same packets, same order, same bytes. Only grouping into TCP segments and tiny timing change.
- **Gate:** yes, `HypixelSafetyManager.isAllowedOn` in `common/.../perf/FlushBatching.java:48-52`; an unknown address counts as not allowed (25-45).
- **Verdict:** fine as it is. It saves system calls; it does not lower input latency. This follows from Netty's known behaviour, not from a measurement.

## 5. Other checks from the brief

| Item | Result |
|---|---|
| Profiler pushes | Inactive profiler unless something records (1423-1449). Cheap |
| Tracy | Frame capture exists only if created at start (743-745, 1367-1371) |
| GPU timer | Only with the debug entry or a recording (1320-1328). Our F3 line turns it on while shown (`v26/mixin/BetterF3GpuMixin.java:16-20`) |
| `RenderSystem` asserts | One thread comparison (`RenderSystem.java:143-147`) |
| GL debug callback | Not installed when the log level is 0 (`gl/GlDebug.java:100-103`). I did not check the default level |
| `glGetError` in clears | macOS only (`GlStateManager.java:261-280`). In transfers: always, see C9-04 |
| `Window` | `updateFullscreenIfChanged` is one comparison (`Window.java:455-461`) |
| `System.gc` | Not per frame: 957 after out-of-memory, 1526 in an emergency path that halts the local server |
| Automatic world screenshot | Local worlds only, once per second until it exists (564-567) |
| Narrator, telemetry | No per-frame use seen in `Minecraft.java`; other classes not searched |

## 6. Top 10

| Rank | ID | What | Expected gain | Risk | Effort |
|---|---|---|---|---|---|
| 1 | C9-01 | Reflex On / Boost on Vulkan | Large when GPU-bound without a pacer, smaller over ours | Medium | M |
| 2 | C9-05 | One sleeper per frame | Needed for C9-01 | Low | S |
| 3 | C9-03 | Cap just under refresh for VRR | 1-2 refresh intervals with vsync | Low | S |
| 4 | C9-02 | Swapchain wait before input | Up to 1 refresh interval with vsync | Medium | M |
| 5 | C9-06 | Pacer blocks instead of spinning | Up to 1 core when GPU-bound | Low-medium | S |
| 6 | C9-07 | Nanosecond partial tick | Smoother at high FPS | Low-medium | S |
| 7 | C9-09 | Borderless flip check | Up to 1 refresh interval, if confirmed | Low | S |
| 8 | C9-04 | Fewer GL error queries | Unknown, count first | Low | S |
| 9 | C9-12 | Gate or drop type-of-service | Anti-ban only | None | S |
| 10 | C9-10 | Adaptive vsync | Fewer one-refresh spikes | Low | S |

Order of work: C9-05, then C9-01, then measure. If Reflex already removes the acquire block, C9-02 is only for AMD and Intel.

## 7. What I read and what I did not

**Read:** `Minecraft.java` run / runTick / renderFrame / tick / handleKeybinds and backend selection; mouse, key and SDL event code; `DeltaTracker`; `Camera` and `LocalPlayer` rotation and send parts; limiter and limit tracker; GL and Vulkan submit, surface and device creation; the D3D12 surface; `Connection`; `TimerQuery`; our latency, Dynamic FPS, borderless, render scale, Fast Quit, input and connection code; reports W4 and inv-1.

**Not read or only partly:**
- The mod jars. What FramePacer 1.2.1, Sodium 0.9.4 and Iris do in this loop is UNVERIFIED. inv-1 says the first two ship with no config from us.
- Most of `Window`, `GlDevice` and `GlDebug`; most of `GameRenderer` and all of `LevelRenderer`.
- Other Minecraft versions. "Ports" lines are expectations unless they say otherwise.
- LWJGL's own classes. That it loads the new Vulkan functions once the extension is enabled is general knowledge.

**UNVERIFIED claims that matter most:** the size of every gain; the real present mode of our borderless window; the DXGI waitable-flag rule; whether Windows sends the type-of-service value; whether the driver's fence wait sleeps or spins; whether any packet depends on the per-frame `pick` at 1339.
