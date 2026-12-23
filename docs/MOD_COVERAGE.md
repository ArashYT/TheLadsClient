# Instance mod coverage

Source: The Lads Client Dev 26.3, audited 2026-09-28. 99 jars contain 98 unique Fabric mod IDs. The duplicate Faster Shadow Mapper jar is collapsed to one compatible release. GoodMC was removed from the pack in 1.2.3, so the tables cover the other 97.

Native means implemented inside Core. Modrinth means an unchanged upstream jar downloaded through its API. Original means an older original project supplies the feature instead of the source instance's newer fork; this is not a claim of identical fork behavior. Missing means it is not included. Removed means the pack stopped shipping it because nothing needs it any more.

| Version | Native source features | Upstream source features | Missing | Total upstream pack jars (including dependencies and existing client extras) |
|---|---:|---:|---:|---:|
| 1.21.1 | 19 | 67 | 5 | 66 |
| 26.3 | 25 | 60 | 5 | 59 |

Connectivity, Cupboard, Fast Async World Save, GPU Memory Leak Fix, and Identify have no verified Modrinth project. These are explicit gaps, not silently substituted jars.

GoodMC: Old Combat & Blockhitting (`goodmc`) was removed from every version in 1.2.3; it previously shipped on 26.3. `tools/sync_instance_mods.py` excludes it through `REMOVED`, so refreshing the pack cannot add it back, and the 26.3 manifest lists it under `retired` with its published hashes. The launcher moves copies it installed to `.lads-mod-cache\retired\goodmc\` (recoverable) and leaves copies you added or modified in place. LadsCore's separate LegacySwing module is unchanged.

1.4.6: Lads Core embeds Capes, Controlling with Searchables, Entity Culling, Entity Texture Features, Entity Model Features, Fix Book GUI, Hovering Hotbar, Ksyxis, Lazy AI, NBT Autocomplete, Optimized Cushions, Quick-Pack, Server Pinger Fixer, Fast IP Ping, Tooltips TXF, World Play Time (Reborn) and ImmediatelyFast (`NATIVE` in `tools/sync_instance_mods.py`), and the manifests retire their jars. Gamma Utils, MotionBlur Plus (with Satin), Sound Physics Remastered and ClientSort left the pack (`REMOVED`); Puzzles Lib and Forge Config API Port only stay on 1.21.11, where Paper Doll needs them.

1.7.0: NoPackCompatCheck left the 26.3 pack (`REMOVED`). No Resource Pack Warnings, still shipped, already hides the outdated-pack warning and confirmation on the resource and data pack screens and lets such packs load. 3D Skin Layers is shipped again on 26.3 and (Forge 1.2.0) 1.8.9: the SkinLayers module switches its player layers.

| Source mod | 1.21.1 | 26.3 |
|---|---|---|
| 3d-Skin-Layers | Modrinth | Modrinth |
| AppleSkin | Modrinth | Native |
| Architectury | Modrinth | Modrinth |
| Async Logger | Modrinth | Modrinth |
| AutoHideHUD | Native | Modrinth |
| AutoReconnect | Modrinth | Native |
| BadOptimizations | Modrinth | Modrinth |
| Balm | Modrinth | Modrinth |
| Better Statistics Screen | Modrinth | Modrinth |
| BetterRenderDistance | Modrinth | Modrinth |
| Capes | Native | Native |
| Chat Heads | Modrinth | Modrinth |
| Chat Signing Hider | Modrinth | Native |
| Classic Minecraft Icon | Native | Native |
| Cloth Config v26.3 | Modrinth | Modrinth |
| Clumps | Modrinth | Native |
| Collective | Modrinth | Modrinth |
| Concurrent Chunk Management Engine | Modrinth | Modrinth |
| Configured Defaults | Modrinth | Modrinth |
| Connectivity Mod | Missing | Missing |
| Continuity | Modrinth | Modrinth |
| Controlling | Native | Native |
| cupboard | Missing | Missing |
| Custom FOV | Modrinth | Modrinth |
| Drippy Loading Screen | Modrinth | Modrinth |
| Dynamic FPS | Modrinth | Native |
| Effectual | Modrinth | Modrinth |
| Entity Model Features | Native | Native |
| Entity Texture Features | Native | Native |
| EntityCulling | Native | Native |
| essential-container | Modrinth | Modrinth |
| Euphoria Patcher | Modrinth | Modrinth |
| Fabric API | Modrinth | Modrinth |
| Fabric Language Kotlin | Modrinth | Modrinth |
| FancyMenu | Modrinth | Modrinth |
| Fast IP Ping | Native | Native |
| fastasyncworldsave Mod | Missing | Missing |
| Faster Shadow Mapper | Modrinth | Modrinth |
| FerriteCore | Modrinth | Modrinth |
| FixBookGUI | Native | Native |
| Forge Config API Port | Removed | Removed |
| FramePacer | Modrinth | Modrinth |
| Fzzy Config | Modrinth | Modrinth |
| Gpu memory leak fix mod | Missing | Missing |
| Hovering Hotbar | Native | Native |
| Identify | Missing | Missing |
| ImmediatelyFast | Native | Native |
| Iris | Modrinth | Modrinth |
| Ixeris | Modrinth | Modrinth |
| Jade | Modrinth | Modrinth |
| Jasione | Modrinth | Modrinth |
| Just Enough Items | Modrinth | Modrinth |
| Konkrete | Modrinth | Modrinth |
| Ksyxis | Native | Native |
| LambDynamicLights | Modrinth | Modrinth |
| Lazy AI | Native | Native |
| LibJF | Modrinth | Modrinth |
| Lithium | Modrinth | Modrinth |
| Melody | Modrinth | Modrinth |
| MezzConfig | Modrinth | Modrinth |
| Mod Menu | Modrinth | Modrinth |
| ModernFix | Modrinth | Modrinth |
| Modpack Core Essentials | Modrinth | Modrinth |
| More Culling | Modrinth | Modrinth |
| Mouse Tweaks | Modrinth | Modrinth |
| MRU | Modrinth | Modrinth |
| NBT Autocomplete | Native | Native |
| Network Protocol Disconnect | Modrinth | Modrinth |
| No Resource Pack Warnings | Modrinth | Modrinth |
| NoPackCompatCheck | Modrinth | Removed |
| NotEnoughAnimations | Modrinth | Modrinth |
| Optimized block entities | Modrinth | Modrinth |
| Optimized Cushions | Modrinth | Native |
| Placeholder API | Modrinth | Modrinth |
| Puzzles Lib | Removed | Removed |
| quick-pack | Native | Native |
| Reese's Sodium Options | Modrinth | Modrinth |
| Resourcify | Modrinth | Modrinth |
| Searchables | Native | Native |
| Server Pinger Fixer | Native | Native |
| Simple Voice Chat | Modrinth | Modrinth |
| Sodium | Modrinth | Modrinth |
| Sodium Extra | Modrinth | Modrinth |
| TCDCommons API | Modrinth | Modrinth |
| Threads | Native | Native |
| TLib | Modrinth | Modrinth |
| Tooltips TXF | Native | Native |
| ViaFabricPlus | Modrinth | Modrinth |
| WaveyCapes | Modrinth | Modrinth |
| World Play Time Reborn | Modrinth | Native |
| Xaero's Minimap | Modrinth | Modrinth |
| Xaero's World Map | Modrinth | Modrinth |
| YetAnotherConfigLib | Modrinth | Modrinth |

Exact project IDs, implementation names and release IDs are in `mod-coverage.json`; hashes, licenses and source links are in each `game-mods/<version>/client-mods.json`.

## 1.21.11 and 1.21.1 client mod pack (1.17.0)

`1.21.11` ships 43 mods (matching the `26.3` client mod set minus unused `Collective`/`MRU`, plus external `Jade` and `ScalableLux`, since `1.21.11` Core gates external Jade via `JadeGate12111`). `1.21.1` ships 41 mods (matching the `1.20.1` client mod set, with Flashback replacing ReplayMod and Sodium 0.8 providing Indium). Prior legacy jars from earlier `1.21.11` and `1.21.1` packs are recorded under `retired` in each `client-mods.json` so returning profiles clean up cleanly.

| Mod | Mod ID | 26.3 | 1.21.11 | 1.21.1 |
|---|---|---|---|---|
| Architectury API | `architectury` | `22.1.7+fabric` | `19.0.1+fabric` | `13.0.12+fabric` |
| BadOptimizations | `badoptimizations` | `2.4.1` | `3.0.1` | `3.0.1` |
| Balm | `balm` | `26.3.0.4+fabric-26.3` | `21.11.9.1+fabric-1.21.11` | `21.0.68+fabric-1.21.1` |
| Better Render Distance | `betterrenderdistance` | `1.2.2` | `1.2.2` | `1.2.2` |
| Better Statistics Screen | `betterstats` | `5.10.0+fn-26.3` | `5.1.0+fabric-1.21.11` | `3.13.9+fabric-1.21` |
| Bobby | `bobby` | — | — | `5.2.4.1+mc1.21` |
| Concurrent Chunk Management Engine (Fabric) | `c2me` | `0.4.2-alpha.0.89+26.3` | `0.3.6.0.0` | `0.4.0-alpha.0.30+1.21.1` |
| Cloth Config API | `cloth-config` | `26.3.172+fabric` | `21.11.169+fabric` | `15.0.166+fabric` |
| Continuity | `continuity` | `3.0.1+26.3` | `3.0.1-beta.1+1.21.11` | `3.0.0+1.21` |
| Effectual | `effectual` | `1.4.2-26.3` | `1.4.2-1.21.11` | `1.4.2-1.21.1` |
| Euphoria Patches | `euphoria_patcher` | `1.11.7-r5.10.1-fabric` | `1.11.8-r5.10.1-fabric` | `1.11.8-r5.10.1-fabric` |
| Fabric API | `fabric-api` | `0.170.0+26.3` | `0.141.7+1.21.11` | `0.116.19+1.21.1` |
| Fabric Language Kotlin | `fabric-language-kotlin` | `1.14.4+kotlin.2.5.0` | `1.14.4+kotlin.2.5.0` | `1.14.4+kotlin.2.5.0` |
| FerriteCore | `ferritecore` | `9.0.0-fabric` | `8.2.0-fabric` | `7.0.3-fabric` |
| Faster Iris Shadow Mapper [FISM] | `fism` | `1.0.7` | `1.0.2` | `1.0.5` |
| Flashback | `flashback` | `0.50.0` | `0.39.10` | `0.39.10` |
| FramePacer | `framepacer` | `1.2.1` | `1.2` | `1.2` |
| Fzzy Config | `fzzy_config` | `0.7.7+fix3+26.3` | `0.7.7+1.21.11` | `0.7.7+1.21` |
| Iris Shaders | `iris` | `1.11.7+26.3-fabric` | `1.10.8+1.21.11-fabric` | `1.8.14-beta.1+1.21.1-fabric` |
| Ixeris | `ixeris` | `4.7.1+26.3-fabric` | `4.7.1+1.21.11-fabric` | `4.7.1+1.21.1-fabric` |
| Jade | `jade` | Native (Core) | `21.1.6+fabric` | Native (Core) |
| Just Enough Items (JEI) | `jei` | `31.14.0.72` | `27.55.0.122` | `19.76.1.484` |
| Lithium | `lithium` | `mc26.3-0.26.6-fabric` | `mc1.21.11-0.21.4-fabric` | `mc1.21.1-0.15.4-fabric` |
| MezzConfig | `mezz_config` | `0.6.10` | `0.7.6` | `0.7.6` |
| ModernFix-mVUS | `modernfix` | `5.27.21-build.2` | `5.26.3-build.2` | `5.25.1+mc1.21.1` |
| Mod Menu | `modmenu` | `21.0.3` | `17.0.1` | `11.0.5` |
| Modpack Core Essentials | `modpackcoreessentials` | `1.2.0` | `1.2.0` | `1.2.0` |
| More Culling | `moreculling` | `1.9.1` | `1.6.2` | `1.0.11` |
| No Resource Pack Warnings | `no-resource-pack-warnings` | `1.5.0` | `1.4.0` | — |
| Not Enough Animations | `notenoughanimations` | `1.12.8` | `1.12.8` | — |
| Text Placeholder API | `placeholder-api` | `3.2.0+26.3` | `2.8.2+1.21.10` | `2.4.2+1.21` |
| Reese's Sodium Options | `reeses-sodium-options` | `mc26.3-2.2.5+fabric` | `mc1.21.11-2.2.9+fabric` | `mc1.21.1-2.2.9+fabric` |
| Resourcify | `resourcify` | `1.8.8` | `1.8.8` | `1.8.8` |
| ScalableLux | `scalablelux` | — | `0.1.6+fabric.c25518a` | `0.1.0.1+fabric.d0d58ab` |
| 3D Skin Layers | `skinlayers3d` | `1.12.0` | `1.12.0` | `1.12.0` |
| Sodium | `sodium` | `mc26.3-0.9.2-fabric` | `mc1.21.11-0.8.15-fabric` | `mc1.21.1-0.8.15-fabric` |
| Sodium Extra | `sodium-extra` | `mc26.3-0.9.4+fabric` | `mc1.21.11-0.9.6+fabric` | `mc1.21.1-0.9.7+fabric` |
| TCDCommons API | `tcdcommons` | `5.10.0+fn-26.3` | `5.1.0+fabric-1.21.11` | `3.12.7+fabric-1.21` |
| TLib | `tlib` | `1.5.0-26.3` | `1.5.0-1.21.11` | `1.5.0-1.21.1` |
| ViaFabricPlus | `viafabricplus` | `5.1.5` | `4.4.15` | `3.4.9` |
| Simple Voice Chat | `voicechat` | `fabric-2.6.28+26.3` | `fabric-1.21.11-2.6.28` | `fabric-1.21.1-2.6.28` |
| Xaero's Minimap | `xaerominimap` | `fabric-26.3-26.6.3` | `fabric-1.21.11-26.6.2` | `fabric-1.21.1-26.6.0` |
| Xaero's World Map | `xaeroworldmap` | `fabric-26.3-1.47.3` | `fabric-1.21.11-1.47.2` | `fabric-1.21.1-1.47.0` |
| YetAnotherConfigLib (YACL) | `yet_another_config_lib_v3` | `3.9.7+26.3-fabric` | `3.8.2+1.21.11-fabric` | `3.8.2+1.21.1-fabric` |
