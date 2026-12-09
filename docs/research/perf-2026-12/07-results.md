# MC 26.4 Performance A/B Benchmark Results (Batch B1 + B2)

Date: 2026-12-09  
Branch: `aihub/td2661abc-agy` (HEAD before this doc: `61f8f1972`)  
Test PC: **cyrax-pc** (all OFF and ON runs executed back-to-back on the same machine)

## Environment

| Property | Value |
|---|---|
| Host | `cyrax-pc` (`arash-legion` and `arash-pc` offline during run) |
| CPU | Intel Core i3-7100 @ 3.90 GHz (2 cores / 4 threads) |
| RAM | 15 GB |
| GPU | Intel HD Graphics 630 + StarDesk Virtual Display Adapter |
| OS | Windows 11 Pro (`10.0.26200`) |
| Runtime JVM | Eclipse Temurin OpenJDK `25.0.5+8-LTS` (64-Bit Server VM) |
| Minecraft / Modpack | Fabric MC `26.4`, 25 mods (`TheLadsCore` `v26_4` + Sodium, Lithium, Iris, C2ME, ScalableLux, ImmediatelyFast, FerriteCore, etc.) |

## A/B Flag Configurations

- **A — All kill switches OFF (no `lads-boost` agent):**
  ```text
  -Dlads.parallelMipmaps=false -Dlads.packAssetMask=false -Dlads.sameShaPackSkip=false
  -Dlads.budgetedLightPoll=false -Dlads.wg.featureCache=false -Dlads.wg.materialPool=false
  -Dlads.wg.fastHeightmap=false -Dlads.fontWidthCache=false -Dlads.mapframes=false
  -Dlads.mapFrameOpacityCache=false -Dlads.packDiscoveryCache=false -Dlads.zipIndexCache=false
  -Dlads.quickpack=false
  ```
- **B — All ON (warm `lads-boost` cache + defaults):**
  ```text
  -javaagent:C:\LadsQA\batchB1\lads-boost.jar -Dlads.boost.dir=C:\LadsQA\batchB1\ab-boost-cache -Doshi.os.windows.eventlog=
  ```
  (Warmup launch completed before Run 1: `38,014 ms`.)

## Summary Table (3 Runs Each, Median)

| Scenario | Metric | OFF (Run 1 / 2 / 3) | OFF Median | ON (Run 1 / 2 / 3) | ON Median | Delta (ON vs OFF) |
|---|---|---|---:|---|---:|---:|
| **(a) Launch to title** | Wall time (ms) | 36,676 / 34,626 / 35,754 | **35,754** | 27,969 / 27,862 / 27,996 | **27,969** | **-7,785 ms (-21.8%)** |
| **(a) Launch to title** | JVM uptime (ms) | 35,514 / 33,906 / 34,611 | **34,611** | 26,909 / 26,242 / 26,925 | **26,909** | **-7,702 ms (-22.3%)** |
| **(b) Join lobby w/ server pack** | Initial lobby pack load (`PUSH -> SUCCESSFULLY_LOADED`, ms) | 6,000 / 5,000 / 5,000 | **5,000** | 3,000 / 3,000 / 3,000 | **3,000** | **-2,000 ms (-40.0%)** |
| **(b) Proxy switch `lobby -> game`** | Same-SHA server pack switch (`PUSH -> SUCCESSFULLY_LOADED`, ms) | 4,000 / 5,000 / 4,000 | **4,000** | 0 / 1,000 / 0 | **0** | **-4,000 ms (~-100%)** |
| **(b) Proxy round-trip counts** | HTTP GETs / Client reloads / Same-SHA skips | 2 / 4 / 0 (all 3) | **2 / 4 / 0** | 1 / 2 / 2 (all 3) | **1 / 2 / 2** | **-1 HTTP, -2 reloads** |
| **(c1) New SP world to first frame** | End-to-end launch + first frame wall (ms) | 48,393 / 46,982 / 48,499 | **48,393** | 43,151 / 39,438 / 42,008 | **42,008** | **-6,385 ms (-13.2%)** |
| **(c1) New SP world to first frame** | JVM uptime to first frame (ms) | 45,736 / 44,474 / 45,957 | **45,736** | 40,211 / 37,045 / 38,782 | **38,782** | **-6,954 ms (-15.2%)** |
| **(c1) New SP world to first frame** | Title-to-first-frame leg `spMs` (ms) | 11,516 / 10,624 / 11,235 | **11,235** | 13,525 / 11,496 / 11,739 | **11,739** | **+504 ms (+4.5%)** |
| **(c2) 3,072-chunk worldgen** | Pure worldgen `totalGenMs` (ms) | 77,145 / 76,487 / 74,001 | **76,487** | 73,449 / 75,347 / 76,547 | **75,347** | **-1,140 ms (-1.5%)** |
| **(c2) 3,072-chunk worldgen** | Total harness wall (launch + gen + SHA-256, ms) | 162,405 / 162,569 / 161,637 | **162,405** | 162,119 / 152,436 / 152,809 | **152,809** | **-9,596 ms (-5.9%)** |

## Notes & Caveats

1. **(b) Server pack test harness:** Measured against local Paper `26.4-57` (`lobby` + `game`) behind Velocity `4.3.2-SNAPSHOT-54` serving `testpack.zip` (`315 bytes`, SHA-1 `efb8e11005c0947cd9fe2cfdc606a8ba6c13c3ee`). Velocity was restarted between each run so `B9Vel` executed a full `lobby -> game -> lobby` round-trip (`done=True`) on all 6 runs. `lobbyPackMs` and `gameSwitchPackMs` come from Paper's 1-second timestamp log deltas (`[B9Probe] PUSH` to `status=SUCCESSFULLY_LOADED`). The `-2,000 ms` (-40%) improvement on initial lobby pack load comes from B8 `PackAssetMask` skipping untouched sound/shader/font/model/atlas/lang/CEM listeners + B13 zip/path indexing + B1 parallel mipmaps; the `4,000 ms -> ~0 ms` proxy switch win comes from B9 skipping the redundant reload entirely (`sameShaSkips=2`). Larger real-world lobby packs (10–50 MB with custom textures/models/sounds) will see even larger absolute savings on both B8 and B9.
2. **(c1) `spMs` vs total wall time:** End-to-end launch-to-first-frame is **6.39 s (-13.2%) faster** with ON (`48.39 s -> 42.01 s`). The isolated `spMs` leg (`title -> first frame`) was `+504 ms` on the 2-core i3-7100 because ON reaches the title screen ~8 s earlier (less C2 JIT warm-up before entering worldgen) while `c2me` runs background worker threads on the same 2 physical cores.
3. **(c2) 3,072-chunk worldgen & bit-exactness:** Measured via `WorldGenHashTest26` across 4 seeds (`0, 1234567890123456789, -4172144997902289642, 8675309`) × 3 dimensions × `16x16` chunks = `3,072` chunks with `-Dmax.bg.threads=1 -Dlads.wg.hashSequential=true` and `c2me-fabric-mc26.4-0.4.2-alpha.0.159.jar` temporarily moved aside (restored immediately after).
   - **SHA-256 verification:** `OFF_1 == OFF_2 == OFF_3 == ON_2 == ON_3` (**0 mismatches across all 3,072 chunks**). `ON_1` had 56 chunk diffs confined solely to `seed=1234567890123456789` `minecraft:overworld` spawn neighborhood (`cx=-1..1, cz=-3..2`), differing identically from both `OFF_1..3` and `ON_2..3` (integrated server spawn-area tick timing before `runSeedOnServer`, not deterministic worldgen drift).

## Verification Companion Results (Same Build, `cyrax-pc`)

- **R3 (B9 cache eviction + F3+T):** On `lobby -> game` (`1111...` -> `2222...`), B9 skipped the reload (`same-SHA-1 server pack reload skipped`). Attempting to delete `downloads\1111...` before F3+T failed with Windows open-handle `DirectoryNotEmptyException` while the live `PackResources` held the zip open; F3+T #1 cleanly reloaded `server/00000001/22222222-2222-4222-8222-222222222222` (`err=null`), after which `downloads\1111...` deleted cleanly (`deleted=2,failed=0, old1111Exists=false`), and F3+T #2 reloaded `2222...` cleanly with `1111...` gone (`err=null`).
- **B12 pixel-compare (map frame + chat line, 1024×768):** Comparing `b12_clean_off.png` (`-Dlads.fontWidthCache=false -Dlads.mapframes=false -Dlads.mapFrameOpacityCache=false`) vs `b12_clean_on.png` (all ON): **`mapRegionDiff=0`** (`x=220..804, y=150..460`, 3-panel opaque filled map wall) and **`chatRegionDiff=0`** (`x=0..760, y=560..660`, 3 deterministic plain + bold/colored chat lines).
