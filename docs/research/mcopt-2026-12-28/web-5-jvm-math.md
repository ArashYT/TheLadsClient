# W5: JVM-level and math-level optimization, JDK 25 (26.4)

Sources and limits:
- The decompiled tree named in BRIEF.md (`mcsrc\26.4`) did not exist. Vanilla facts come from `javap -c -l` on the Loom cache jar `minecraft-merged.jar` 26.4. Line numbers are the class LineNumberTable lines.
- `openjdk.org/jeps/519` and one JetBrains post returned 403, so JEP facts are from search summaries and secondary pages (marked "secondary").
- Nothing was measured here. Every gain for our client is an estimate.
- No published Minecraft client benchmark of frame-time percentiles across G1 / ZGC / generational Shenandoah on JDK 25 was found.

## A. JVM

### W5-01 GC choice for gameplay was tuned for startup only; Mojang now ships ZGC
- Where: `TheLadsLauncher/Services/LaunchService.cs:580-612` (Java 17+ set); Mojang 26.4 version json `arguments.default-user-jvm` (Loom cache `mojang_minecraft_info.json`).
- Problem: on Java 25 we force `-XX:+UseG1GC -XX:MaxGCPauseMillis=50 -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40`. A 50 ms pause goal permits pauses of about 3 frames at 60 fps and 7 at 144 fps. The code comment says the set was chosen for load time. Mojang's own 26.4 default on Windows 10 1803+ is `-XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+AlwaysPreTouch -XX:+UseStringDeduplication`. That CmlLib 4.0.6 does not add these is inferred (two collectors would stop the JVM), UNVERIFIED in a launch log.
- Fix: A/B on the gameplay scenario, then change the Java 25 branch only. Arms (same `-Xmx`):
  - A (today): current line.
  - B: `-XX:+UseG1GC -XX:MaxGCPauseMillis=20` plus today's other flags (also one run with the two `G1*NewSizePercent` flags removed, so G1 can shrink young gen to meet the goal).
  - C: `-XX:+UseZGC -XX:+UseStringDeduplication`.
  - D: `-XX:+UseShenandoahGC -XX:ShenandoahGCMode=generational` (flag exists in local Temurin 25; presence in the runtime we ship to players UNVERIFIED, and `IgnoreUnrecognizedVMOptions` could hide a miss).
  - `MaxGCPauseMillis` is not a manageable flag (PrintFlagsFinal), so it cannot be switched after startup.
- Thread: all (stop-the-world).
- Already covered by: nobody.
- Gain: fewer GC frame spikes; unknown size, guess. ZGC costs throughput and memory (no compressed oops). A third-party guide reports lower average FPS on few-core CPUs ([DataDalton guide](https://github.com/DataDalton/Minecraft-Performance-Guide/blob/main/Java%20Arguments/README.md)); [brucethemoose](https://github.com/brucethemoose/Minecraft-Performance-Flags-Benchmarks) saw a "significant" ZGC client FPS hit (older JDK) and preferred Shenandoah for clients.
- Risk: low code risk. ZGC with 2-4 GB heap and large packs can stall on allocation. Choose per heap size and core count (e.g. ZGC only with 8+ threads and 6+ GB), threshold to be measured. Kill switch: launcher setting.
- Proof: PresentMon frame times (p99, p99.9, count > 16.7 / 33 ms) plus `-Xlog:gc*,safepoint:file=gc.log`, on a fixed flight path through new terrain and a fixed server-join scene, 3 runs per arm. Also record load time and working set.
- Ports: 1.21.11 / 1.21.1 / 1.20.1. On Java 21 the ZGC arm is `-XX:+UseZGC -XX:+ZGenerational`. Sunflower MC (300+ mods) is where GC pauses likely matter most. 1.8.9 (Java 8) keeps its set.

### W5-02 String deduplication and AlwaysPreTouch (Mojang defaults we dropped)
- Where: same launcher branch.
- Problem: neither flag is set on Java 17+. Dedup was removed for startup CPU. AlwaysPreTouch commits `-Xms` (our 2 GB floor) at boot and moves first-touch page faults out of gameplay.
- Fix: add as separate A/B arms on top of the W5-01 winner: `-XX:+UseStringDeduplication`; `-XX:+AlwaysPreTouch`.
- Thread: GC threads / startup.
- Already covered by: nobody (Mojang's launcher sets both).
- Gain: dedup: less live heap in big packs, guess. PreTouch: fewer early hitches, small, guess; adds startup time.
- Risk: PreTouch raises committed RAM on 8 GB PCs.
- Proof: heap after full GC with/without dedup (Sunflower MC); boot time and first-60 s frame times with/without PreTouch.
- Ports: all Java 17+.

### W5-03 Compact object headers: already on; keep, do not extend blindly
- Where: `LaunchService.cs:619-622` (`javaMajorVersion >= 25`, not Forge 1.8.9).
- Problem: none. JDK 27 makes it default (JEP 534, [The Register](https://theregister.com/devops/2026/09/16/java-27-grows-up-makes-better-choices/5296707): SPECjbb2015 22 % less heap, 8 % less CPU). Mojang also sets it.
- Fix: none. No confirmed mod crash from the flag was found; one unproven suspicion for a rare Create crash ([PR](https://github.com/acemagex/Faetouched/pull/116)). Our own code records access violations with Forge 1.8.9 transformers.
- Already covered by: our launcher.
- Gain: realised. 1.21.1 / 1.21.11 run Java 21, where the flag does not exist. Running them on Java 25 to get it is a separate compatibility project.
- Risk/Proof: if a Sunflower-on-25 test is wanted, full pack boot + pack crash sweep.

### W5-04 Allocation profile of our own client has never been recorded
- Where: client-wide.
- Problem: which per-frame and per-tick garbage actually dominates is unknown. Static scanning shows nothing obviously large left in vanilla HUD (the `String.format` sites under `client.gui` are debug screen / debug charts).
- Fix: record `-XX:StartFlightRecording=duration=120s,settings=profile,filename=alloc.jfr` (event `jdk.ObjectAllocationSample`), or async-profiler `-e alloc` / spark. Attach-based tools are blocked by our `-XX:+DisableAttachMechanism`, so start recording from the command line in QA.
- Thread: n/a. Already covered by: n/a.
- Gain: none directly; it gates W5-09 to W5-11 and any HUD/module allocation work.
- Risk: none (QA only). Proof: top 20 allocation sites for idle world, flying, busy server lobby, Sunflower MC.
- Ports: all.

### W5-05 Flags to leave alone
| Flag / option | Verdict |
|---|---|
| `-XX:+UseLargePages` | Windows needs the lock-pages privilege / elevation ([brucethemoose](https://github.com/brucethemoose/Minecraft-Performance-Flags-Benchmarks)). Do not ship. |
| `-XX:+UseNUMA` | Player PCs are single-node. No-op (reasoned). |
| `-XX:ReservedCodeCacheSize` | Already 512m on Java 17+ (default about 240m). Done. |
| Aikar flags | Server-oriented G1 set; do not copy to the client. Subsumed by W5-01 arms. |
| `-XX:MaxInlineLevel`, `InlineSmallCode`, `CompileThreshold` | No current evidence for a client gain. Skip unless JFR shows inlining failures. |
| `-XX:+EnableDynamicAgentLoading` | Default true with a warning; we disable attach anyway. No performance effect. |
| GraalVM JIT | Old claims of 20 %+ on server worldgen (brucethemoose). Needs a different runtime, only G1, licence and distribution questions (UNVERIFIED for JDK 25). Reject. |
| `-XX:+DisableExplicitGC` | Already set. |

### W5-06 Forward look: JDK 26 / 27 / 28
- JDK 26 JEP 522: G1 throughput +5 to 15 % in reference-heavy code ([inside.java](https://inside.java/2026/06/09/jdk-26-performance-improvements/)). JEP 516: AOT object cache works with any GC, including ZGC.
- JDK 27: compact headers default (JEP 534), G1 default everywhere (JEP 523), Vector API 12th incubator (JEP 537) (secondary).
- JDK 28 (March 2027, planned): JEP 401 value classes as preview ([InfoQ](https://infoq.com/news/2026/08/jep401-value-objects-preview)). Not usable by a mod for `Vec3`/`BlockPos` until Mojang adopts it.
- Action: none now. Mojang's runtime for 26.4 is Java 25 (`java-runtime-epsilon`). Re-test GC arms when Mojang moves runtime.
- Escape analysis: C2 keeps a `BlockPos`/`Vec3` allocation when the object escapes (stored, returned or passed through a call that is not inlined, including megamorphic calls) or when a small array (`values()`) is indexed with a non-constant index. Mixin wrappers can push methods over inlining limits (reasoned, UNVERIFIED per site). So judge allocations by JFR, not by reading source.
- Ports: n/a.

## B. Math

### W5-07 Vector API, FFM, fma: nothing to add
- Where: C2ME 0.4.2-alpha.0.159 (shipped) contains `c2me-opts-math` (PerlinNoise samplers) and `c2me-opts-natives-math` (bundled Windows DLL; noise, aquifer, biome lookup, end islands). Its `vanillaWorldGenOptimizations.nativeAcceleration.enabled` default reads as true in the bytecode, `allowAVX512` false.
- Problem: the worldgen math that Vector API / FFM would target is already native. `jdk.incubator.vector` needs `--add-modules` (we control args) and stays incubating through JDK 27.
- Fix: only verify in a 26.4 log that the native library loads (needs Java 22+, [C2ME issue](https://github.com/RelativityMC/C2ME-fabric/issues/367)). A third-party pack reports a native-memory leak with it on 1.21 ([PR](https://github.com/InvalidArgument3/Autisnautics-1.21/pull/114), single report, UNVERIFIED): watch process memory in the Sunflower MC / long-flight soak.
- Thread: worker. Already covered by: C2ME. Gain: realised. Risk: determinism is C2ME's claim, not checked by us. Proof: log line + same-seed region hash with the option on/off. Ports: 26.x.

### W5-08 Sine table, atan2, invSqrt, floor, hashing, bit storage, locks: covered or already fine
| Item | Vanilla 26.4 | Status |
|---|---|---|
| `Mth.sin/cos` (`Mth.java:60,68`) | 65,536-float table, 256 KB | Lithium `math.sine_lut`: 16K-entry (64 KB) quarter table using symmetry, bit-identical and self-checked at class init ([source](https://github.com/CaffeineMC/lithium/blob/develop/common/src/main/java/net/caffeinemc/mods/lithium/common/util/math/CompactSineLUT.java)). Do not replace. |
| `Mth.atan2` (`:429`) | table based | Fine. |
| `Mth.invSqrt` (`:496,500`) | JOML `invsqrt` | Fine. |
| `Mth.floor` (`:80,84`) | `Math.floor` intrinsic | Fine. |
| `Mth.getSeed` (`:367`) | integer arithmetic | Fine. |
| `SimpleBitStorage.get` (`:197`) | multiply-based cell index, range check | Fine; Lithium `chunk.*`. |
| `PalettedContainer.acquire` -> `ThreadingDetector.checkAndLock` (lock + semaphore per access) | real overhead | Lithium `chunk.no_locking`. |
| `PoseStack.pushPose` (`:60`) | reuses pooled `Pose` | Already fixed by Mojang. |
| BlockState neighbors (`StateHolder`) | `S[][]` arrays, no Guava `Table` | FerriteCore's largest saving on old versions (about 600 MB, [summary](https://github.com/malte0811/FerriteCore/blob/HEAD/summary.md)) is gone in 26.4. |
| Noise, NBT maps, chunk serializer | | C2ME (`opts-math`, `natives-math`, `opts-allocs`, chunk serializer), Lithium `alloc.nbt`. |
| VoxelShape | | Lithium `shapes.*`. |
| `Math.sin` in particles/renderers | intrinsic, 30 hot-package sites | Too rare to matter (reasoned). |

### W5-09 `values()` clones left outside Lithium
- Where: `LeavesBlock#updateDistance` (`:110`), `FireBlock` (`:112,266,281`), `MultifaceBlock` (`:76,86`), `CloudRenderer#buildExtrudedCell` (`:326`), `LevelEventHandler#levelEvent` (`:135,263`), `Shulker#findAttachableSurface` (`:432`), `ParticleUtils` (`:21`). About 100 `Direction.values()` sites in total, many in `<clinit>` or data generation.
- Problem: each call clones a 6-element array unless C2 removes it.
- Fix: `@Redirect` to a shared static array (read-only loops only), only for sites JFR shows. Lithium `alloc.enum_values` covers piston and redstone wire.
- Thread: server / render. Already covered by: partly Lithium.
- Gain: very small, reasoned. Risk: mixin overlap with Lithium/C2ME; a caller that mutates the array. Proof: JFR allocation share of `Direction[]`. Ports: all versions.

### W5-10 JOML system properties: reject as a default
- Where: `org.joml.Options` ([source](https://github.com/JOML-CI/JOML/blob/main/src/main/java/org/joml/Options.java)): `-Djoml.useMathFma=true`, `-Djoml.fastmath=true`, `-Djoml.sinLookup=true` (all default false).
- Problem: they could speed CPU-side matrix math in rendering, but game logic also calls JOML in 26.4 (`CrossbowItem`, `Entity`, `Display`, `AABB$Builder`, `Vec3`).
- Fix: none. They would change rounding in logic that must stay vanilla-identical (projectile direction on the integrated server, and anything derived from it that a client computes).
- Already covered by: nobody. Gain: small, guess (Sodium already owns the heavy vertex paths). Risk: parity; without CPU FMA it is much slower. Ports: 1.19.3+.

### W5-11 Random sources and `VertexConsumer` temporaries: low value
- Where: `LegacyRandomSource#next` (`:44`, `AtomicLong.get` + `compareAndSet`); `VertexConsumer#addVertex(Matrix4fc,...)` (`:120`, `new Vector3f`) and `#putBakedQuad` (`:56`, two `new Vector3f`).
- Problem: uncontended CAS per random draw; a temporary per vertex/quad if C2 does not remove it.
- Fix: none for now. A non-atomic random changes threading behaviour; "Faster Random" breaks vanilla parity and is archived ([Modrinth](https://modrinth.com/mod/faster-random)). Touch vertex temporaries only if W5-04 shows them (Sodium covers many of these paths).
- Thread: server, worker / render. Already covered by: Sodium (part of vertex paths). Gain: tiny, guess. Risk: RNG order. Proof: JFR. Ports: all.

### W5-12 LWJGL checks
- Where: launcher args. `-Dorg.lwjgl.util.NoChecks=true` turns off LWJGL argument checks.
- Problem: small per-GL/native-call overhead. Fix: A/B only. Already covered by: nobody.
- Gain: very small, guess (not measured, not sourced here). Risk: a catchable Java error becomes a native crash. Recommendation: do not ship without a measured gain. Ports: 1.13+.

## Ranked top 10
| Rank | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | W5-01 GC A/B for frame times (G1 pause goal, ZGC, gen. Shenandoah) | medium-high for stutter, unmeasured | low-medium | M |
| 2 | W5-04 JFR allocation profile | enables the rest | none | S |
| 3 | W5-02 String dedup / AlwaysPreTouch arms | small-medium | low | S |
| 4 | W5-07 Verify C2ME natives load, watch native memory | protects an existing gain | none | S |
| 5 | W5-03 Compact headers on Java 21 profiles via Java 25 | medium memory on Sunflower MC | high | L |
| 6 | W5-09 Remaining `values()` clones | very small | low | S |
| 7 | W5-06 Re-test on next Mojang runtime (G1 +5-15 %) | medium, later | low | S |
| 8 | W5-12 LWJGL NoChecks A/B | very small | medium | S |
| 9 | W5-11 Vertex temporaries | tiny | low | M |
| 10 | W5-10 JOML fastmath / FMA | small | parity (reject) | S |

W5-05 and W5-08 are "do nothing" findings. No item here changes anything sent to a server. No item changes worldgen output except where marked rejected.
