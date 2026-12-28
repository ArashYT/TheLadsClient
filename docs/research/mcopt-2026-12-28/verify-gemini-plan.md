# Fact check of PLAN-gemini.md

**Summary.** Numbers: about 90 match their source, 4 are wrong or not found, 6 are mislabelled or misattributed. Phase table rows (54): 40 no problem found, 0 schedule a variant a verify report marked WRONG or UNSAFE, 14 have a labelling, condition or consistency problem. All finding IDs cited exist. No static check here replaces a build or game run; none was done.

## Problems (PLAN-gemini.md line numbers)

| Line / item | Plan says | Source says | Severity |
|---|---|---|---|
| 209, disagreement 4 | "workers hit 82-99% in models/atlases" | Not found. prof-1:103 "99.5 % resource reload, of which models 43.3 %, atlas/mipmaps 33.5 %"; prof-1:40 "machine up to 82 %". Also omits that blaze3d is higher across all threads than on main. | High (invented figure) |
| 50, 186, GC A/B (Top 15 #1) | Scheduled and ranked first | BRIEF.md:10 "Ruled out: ... heap/GC flag tuning". The plan never says it overrides this. web-9 P8 notes the same rule. | High |
| 126, 200, Sunflower gains | "(measured shares W9)", Top 15 "measured (costs)", including P6 ~0.6 s and P2 ~1 s | web-9 P6: "Gain: up to about 0.6 s; guess", "Risk: high". P2 is "up to about 1 s ...; reasoned"; P4 is "up to about 0.5 s". Only the costs of some are measured. | High |
| 55, Particle RNG | "Cuts 2.8% XoroshiroRandomSource / particle alloc (measured share)" | prof-1:204 "`XoroshiroRandomSource.<init>` \| 2.8", no thread or particle attribution. Particles use `RandomSource.create()`, the legacy source (code-6 C6-04: "each legacy one also carries..."), so the particle redirect cannot cut this Xoroshiro site. At most the lazy-Gaussian half touches it. | High |
| 112 and 197, RenderPearl | "0.3-1.5 ms/frame" (line 112), "0.4-1.9 ms/frame" (line 197) | Neither range is in any source, and they disagree. gemini-2: G2-01 0.3-1.2, G2-02 0.2-0.8, G2-07 0.1-0.4 (all reasoned). verify-gemini-2 also calls the G2-02 round-trip cost "overstated". | Medium-High |
| 186, Top 15 #1 | "1% low 60.7->78.3+ ... measured (pause impact)" | 78.3 is prof-1's ceiling with all GC time removed. A collector change cannot reach "78.3+"; line 50 correctly says "ceiling". | Medium-High |
| 188, Top 15 #3 (also 98) | "~6-8 s ... (`07-results`)", confidence **measured** | web-3 W3-02: "about 6-8 s ... (from our measured warm/cold gap; reasoned)", and it cites perf-2026-12/02 ("about +8 s", a 26.3 figure), not 07-results. | Medium |
| 99, DFU join | "0.2-0.7 s DFU overlap (estimate)" | Not found. gemini-3 G3-02: "300-1,200 ms"; code-5 C5-09: "a guess, 0.2-0.5 s, less on 4 cores". | Medium |
| 192, Top 15 #7 | "(14.8% workers + 85 KB/chunk, `prof-1`)" | 85 KB/chunk is not in prof-1; it is gemini-1's reasoned figure (verify-gemini-1:69). 14.8% is all palette work, not the share G1-02 can remove. | Medium |
| 64, single pacer | "fixes 144 cap falling to 139.7 (`G8.md` estimate)" | G8 only measures 139.7 (p2 summary `avgFPS=139.7`). No source says one pacer owner fixes it. | Medium |
| 36, 187, startup stalls | "1.6-2.5 s off 17.5 s startup (**measured**)"; proof bar ">=1.5 s" on Legion + arash-pc | prof-1 measured blocked waits, not a saving. prof-1:55 "The disk flushes ran on an HDD; an SSD should be faster. The Patreon wait depends on the network." The bar may be unreachable on arash-pc. | Medium |
| 38, 188, core slimming | "Targets ... 15.3% startup stack share" | prof-1 gives 15.3% as `EnumValuesHook` on the stack, mostly as a wrapper. It is not removable time. | Low-Medium |
| 116, Ixeris | "Ixeris 8 kHz: 12->121 FPS", risk Med | W6-14 is the author's figure against plain input handling. verify-gemini-6-7 G6-03: "Buffered raw input already remade (`RawMouseBatch`)". Omits W6-14: "Overlaps our `RawMouseBatch`, FramePacer and `LowLatencyTuner`: conflict risk" and the alt-tab freeze. | Medium |
| 103, parallel reload | Parallel `Commands` ctor, only `finalizeRecipeLoading` excluded (safe) | verify-gemini-3: "Mod command registration is the main risk" (it would run off thread). Condition missing. | Medium |
| 117, tick bundle | "`checkInsideBlocks` zero-alloc", `PathFinder array+reverse`, `LevelTicks` gate, with no conditions | Safe variants, but verify-gemini-4 conditions are missing: G4-06 "not re-entrancy safe", exact float and visit order; G4-09 keep HashMap iteration and first-minimum tie; G4-15 gate "Only with all the update points above". `checkInsideBlocks`/`isInWall` also run for the local player, so line 168's bit-identical condition should cover them too. | Medium |
| 23 and 159, fast close | "close screen only" offered as an ungated alternative | W3-01: hiding early while sending at the vanilla moment is "more work, movement still needs checking". That check is not in the row or its proof. | Low-Medium |
| 128, ScalableLux on 1.20.1/26.3 | "Ship ScalableLux ... Eliminates ... clones" | code-2 C2-12: "if compatible builds exist (not checked)". Caveat dropped. | Low-Medium |
| 193, Top 15 #8 | "Targets 17.9% Noise+DF ... + 36 KB/chunk", **measured** | The share is measured; DFC's gain is "unmeasured here" (W1-02), and the G1-03 buffer pool does nothing for Noise+DF. | Low |
| 22, latency telemetry | Phase 0 reads `vkGetLatencyTimingsNV` | Needs the Reflex swapchain setup scheduled in Phase 3. | Low |
| 211, present ID | Attach `VkLatencySubmissionPresentIdNV` on submit | verify-gemini-6-7 sided the other way: "not needed" ("most applications do not need" it). Harmless, but the plan does not mention the verdict. | Low |
| 167-170, anti-ban table | Rules on `G5-10`, `C2-06`, `C9-07` | None of the three is scheduled in any phase. | Low |
| 196, Top 15 #11 | "frees ~1 spin core (GL)" | code-9 C9-06 "up to one core while GPU-bound"; verify-gemini-6-7 G7-03 is PARTLY. | Low |

## Questions asked

- **Unsafe items.** None found scheduled in its unsafe form. G1-01 (region kept), G1-03 (buffers only), G1-09 (arrays reset), G2-07a (`Subpass.equals`), G3-02 (join move only), G3-08 (memory connection only), G3-09 (no early `finalizeRecipeLoading`), G4-07 (int section compare and `ChunkPos.pack`), G4-13 (`SimpleMap` only), G4-15 (gate, not heap), G5-02 (`.join()` kept), G5-05 (encode on server), G5-06 (copy in packet turn), G7-01 (both extensions, as the verify report allows). G2-02 uses the mapped flag only and does not propose the frame-long view.
- **Scheduled and dropped.** No real contradiction: G1-01, G1-03, G2-07a, G2-08, G3-08, G3-09, G4-07, G4-15, G5-06, G6-12, C8-20 are each a different sub-part or variant.
- **Anti-ban.** No scheduled item found that clearly changes what is sent to a remote server without a gate or drop. Soft gaps: the fast-close "screen only" route (line 23) and client-side physics rewrites (line 117). Phase 7 P6 (registry remap) is not in section 4; web-9 states "No change to what is sent".
- **ScalableLux on 26.4.** Shipped: 0.3.0 (0.3.0-alpha.0.10; BRIEF.md:9, inv-1:220). Newer: 0.3.0-alpha.0.19+26.4, 2026-12-08 (web-1:111). The plan's "0.10 -> 0.19" is correct shorthand.

## Numbers checked and correct

- Startup 17.49-17.97 s, 18.70 s no-JFR, 0.83-0.85 main core.
- Knot 43.9%, spongepowered 40.1%, Bootstrap 29.2%, initCache 14.0%, EnumValuesHook 15.3%.
- Reload 32.4% all-thread; models 43.3%, atlas 33.5%.
- Patreon 1310-1472 ms, sodium-extra 307-1056, stdout 383-908, Voice Chat 121-306; 2.3-3.3 s (13-19%).
- S2 425.3 fps, 1% low 60.7, p99 9.90, max 52.86; S3 467.3, 67.9.
- C2ME 4.3 cores 60.9%; Terrain 55.6, Material 21.0, Noise+DF 17.9, Palette 14.8, sched 11.4, Aquifer 6.2, Biomes 6.3 / 9.1.
- Builders 1.9 cores 20.2%; biome copy 32.8 (20.2 + 13.7); about 6.6% of S2 CPU (derived).
- Render 0.93 core; Xaero 26.0, MapWriter 14.3, Fabric 16.7, Sodium 14.6, ours 10.14, HUD 6.3.
- Allocation 499 / 603 MB/s; ConsistentBitArray 5.8 (27.6 render); OreFeature 5.5; SectionOcclusionGraph 3.2-6.9 (15.2 render); ItemHolder 5.1.
- GC about 26 ms, max 45.6-46.9; 30/32 and 26/26; 60.7 -> 112.4; 67.9 -> 107.3; 78.3 as a ceiling.
- World create 8.49 s, spawn 4463 ms, 57.5 / 25.7%; rejoin 3.45 s, 895 + 696 ms, 1.59 s / 46%, 10/29 samples.
- Entities 10.2, blaze3d 7.8, GUI 3.4-9.9; entity ticks 14.7, tickets 16.1; autosave 27.8%, 0.26 core, 3.1%.
- Sounds 0.2 / 0.5%, structures 1.5%, chunk parse 3.9%, blaze3d 3.1% of main.
- arash-pc (G8 and p2 summary): 525.5 / 172.5 / 4.86; 411.9 / 176.9; 59.9 / 42.9 / 20.1; 139.7 / 90.5 / 8.76; entity 525.4 / 187.2; CPU 1.80, GPU 0.96, GPU wait 14.5.
- arash-pc GC: 172 pauses, 1234 ms, max 28.4; about 60 / 470 ms per capped or stress leg.
- ScalableLux 0.10 -> 0.19; FerriteCore 9.0.0 MIT, "tens of MB"; StructureLayoutOptimizer 1.1.8+26.4; C2ME DFC 0.169+26.4.1.
- Ixeris 12 -> 121 FPS and version 4.7.1 advice (author's); OBE 50 -> 470 (author's benchmark, 26.1.2).
- Blindspot 455 -> 1188 and 731 -> 869 FPS (author's numbers; our remake is unmeasured).
- 36 KB/chunk biome buffers, about 4 KB/section and 12 MB/s light copies, 4-5 registry stream passes (all reasoned).
- G3-01 0.2-1.5 s (reasoned); W9 P1 0.6-1.5 s, P3 0.3-0.5 s (saving not measured).
- 3,072-chunk worldgen hash set (07-results); LWJGL 3.4.3-mojang; current G1 MaxGCPauseMillis=50.
