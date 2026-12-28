# mcopt 2026-12-28 tasks (chat t88c14657)
[x] 1 Decompile 26.4 on Legion, copy to arash-hp lads-qa-ab\mcsrc\26.4
[x] 2 Web research agents (W1-W9) reports
[x] 3 Inventory of our own perf code + shipped mods (I1)
[x] 4 Claude code-analysis agents (C1-C9) reports
[x] 5 Gemini code-analysis + web agents (G1-G7) reports
[x] 6 Baseline profiles: Legion (startup, worldgen) + arash-pc (frame time, latency) before 21:00
[x] 7 Cross-check findings vs profiles vs shipped mods
[x] 8 Claude plan + Gemini plan + merged preview (PLAN.md)
[x] 9 Commit, merge, QA cleanup on both PCs, reply with preview

## Measure + implement (owner 2026-12-28 18:20: "do all of that, I want to see before and after results")

- [ ] M1 arash-pc rig rebuilt (`C:\LadsQA\mcopt\p2`, A/B variants), baseline "before" taken
- [ ] M2 Legion rig rebuilt (`F:\LadsQA\work\mcopt\p1`, A/B variants), baseline "before" taken
- [ ] M3 Legion build tree (own clone, `:v26_4:jar`)
- [ ] I1 own-code frame costs: particle hook boxing, `cullPitCrowdPlayer`, light cache
- [ ] I2 frame pacing: one sleeper, no spin
- [ ] I3 Reflex On / On + Boost (Vulkan `VK_NV_low_latency2`), AMD Anti-Lag
- [ ] I4 startup: Xaero Patreon wait off the main thread, sodium-extra config flush
- [ ] I5 rejoin: `level.dat` / `session.lock` off the render thread
- [ ] I6 Sodium costs: section cache clean-up, biome copy; Xaero map time slice
- [ ] I7 worldgen: identity checker + surface rule / noise work (bit-identical)
- [ ] I8 GC flags A/B
- [ ] I9 phase-0 safety leftovers (parallel entity tick default, light budget floor, EnumValuesHook switch)
- [ ] M4 "after" runs on both rigs, before/after table in `RESULTS.md`
- [ ] M5 merge, release note, QA clean-up
