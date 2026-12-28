# mcopt 2026-12-28: shared brief for every research agent

Owner goal: optimize Minecraft's own bad code inside Lads Client: chunk generation, math, rendering, code cleanup, startup time, NVIDIA Reflex (On + Boost), and anything that can go async / off the main thread. This phase is RESEARCH + PLAN only. No game code is changed in this phase.

## Ground facts
- Target: Minecraft Java **26.4** (default profile, Fabric, JDK 25, unobfuscated Mojang names). Other profiles: 1.21.11, 1.21.1 (Sunflower MC pack, 300+ mods), 1.20.1, 1.8.9. Say when a finding also applies to them.
- Decompiled 26.4 source (Vineflower, read-only, NEVER copy into the repo, quote 10 lines max): `C:\Users\Administrator\lads-qa-ab\mcsrc\26.4\` (net/minecraft/..., com/mojang/...).
- Our mod: `TheLadsCore/` (common + v26_4 ...), startup agent `TheLadsBoost/`, launcher `TheLadsLauncher/` (C#).
- Mods already shipped on 26.4 (`TheLadsLauncher/game-mods/26.4/client-mods.json`): Sodium 0.9.4, Lithium 0.27.1, C2ME 0.4.2-alpha, ScalableLux 0.3.0, BadOptimizations 3.0.2, FramePacer 1.2.1, Better Render Distance, Iris 1.12.5, Sodium Extra, 3D Skin Layers, Xaero maps, Flashback, Voice Chat. NOT shipped on 26.4: ModernFix, FerriteCore, ImmediatelyFast, EntityCulling (we have our own), Krypton. A finding these mods already fix is NOT a finding: name the mod and move on (unless the mod is not shipped and we could remake the fix).
- Already done or ruled out by us: read `docs/research/perf-2026-12/00-summary.md` and `07-results.md` FIRST. Do not re-propose those (oshi flag, epoch cache, flush batching, parallel mipmaps, Boost class cache, PackAssetMask, budgeted light poll, worldgen feature cache / material pool / fast heightmap, FontWidthCache...). Ruled out: parallel `Blocks` initCache (shape race), heap/GC flag tuning, own density-function compiler / Vector API / fma in worldgen (breaks same-seed-same-world) unless you can prove bit-identical output.
- Hard rules for every idea:
  1. Worldgen output must stay bit-identical for the same seed. Game logic must stay vanilla-identical (collision, RNG order, tick order).
  2. Anti-ban: nothing may change what the client sends to a server (packets, order, timing patterns that look automated). Client-internal and integrated-server-only work is fine. Flag anything that touches the network.
  3. Must coexist with Sodium / Lithium / C2ME / ScalableLux / Iris mixins.
  4. Every change gets a `-Dlads.<name>=false` kill switch.

## What to write
One Markdown report, path given in your task. No other file edits. No builds, no game runs unless your task says so.
Each finding:

```
### <ID> <short title>
- Where: <class#method> (<file>:<line> in the decompiled tree, or URL for web finds)
- Problem: what is slow/wasteful and why (evidence: code path, allocation, complexity, call frequency, or a cited measurement)
- Fix: concrete change (mixin target + what it does / JVM flag / launcher change / native lib)
- Thread: main | render | server | worker; can it go async or be batched? what must stay on-thread and why
- Already covered by: <mod or "nobody"> (check, do not guess)
- Gain: estimate + how sure (measured by someone / reasoned / guess)
- Risk: determinism, anti-ban, mod conflicts, crash classes
- Proof: the A/B test that would show it (metric + scenario)
- Ports: which other MC versions have the same code
```

End the report with a ranked top-10 table (ID, gain, risk, effort S/M/L).
Be exact: real class and method names, real line numbers, real URLs. Mark anything you did not verify as UNVERIFIED. Wrong is worse than missing.
Your final message back: 150 words max, top 5 findings + report path.
