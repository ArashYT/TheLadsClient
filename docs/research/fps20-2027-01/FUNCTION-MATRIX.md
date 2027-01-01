# Lads Client function matrix (26.4) - static inventory 2027-01-01, nothing built or run

Source roots: `C` = TheLadsCore/common/src/main/java/com/thelads/core, `V` = TheLadsCore/v26_4/src/main/java/com/thelads/core/v26_2. Registry: C/config/ModuleManager.java + C/modules/ExtraModules.java + C/client/hud/{ServerHudElement,RunHudElement}.java. Gate: C/client/HypixelSafetyManager.java (another session holds claims on it, ModuleManager-adjacent files and fabric.mod.json: re-check before use).

## Reading the module tables
- Def: on / off / AO (always on) ; h = hidden from menu. Gate: G = whole module gated, g = part gated.
- Hook: R render/HUD frame, T tick, P packet/network. Heuristic from referencing files and mixins; verify before optimizing.
- Check: in-game probe/QA class that references the module (a reference, not proof it asserts behaviour). U = common/v26_4 unit tests exist. NC = NOT COVERED (no behaviour probe).
- Every module also gets `sweep` (toggle on, change + read back every option, restore, gate check; C/client/qa/FeatureSweepQa.java). Sweep does not test behaviour. DiscordRPC skipped by default.
- Probe short names: HText=HudTextQa, HEdit=HudEditorQa, HCover=HudCoverQa, HLay=HudLayoutQa, BgS=BgShadowQa, Flick=HudFlickerCapture, F1914=F1914Qa, NImp=NativeImprovementsProbe, Anim=Anim172/1910/1911Capture + NativeOldAnimationsProbe + OldAnimationsCapture.

## HUD modules
| Module | Def | What | Hook | Gate | Check |
|---|---|---|---|---|---|
| Autohide | off | fade HUD while idle | RT | | Hud170Capture, HCover, U |
| Jade | on h | block/entity info overlay | PRT | G | Flick, Version133Probe, U |
| Clock | off | local clock | RT | | NImp |
| Stopwatch | off | timer with keys | RT | | NImp |
| ItemCounter | off | count held item kinds | RT | | NImp |
| ReachDisplay | off | last attack distance | RT | G | NImp, U |
| ServerAddress | off | server address | RT | | NImp, U |
| PortalCoordinates | off | nether/overworld XZ | RT | | NImp |
| FPS | on | FPS | RT | | HText, HEdit, NativeHudEditorProbe, U |
| Minimap | on | Xaero minimap controls | RT | G | Hud170Capture, LadsApiQa, U |
| BossBar | on | move/resize boss bar | RT | | NativeTabTweaksProbe, F1914 |
| ActionBar | on | action bar | R | | ActionBarCapture, ActionBarQa |
| Coordinates | on | XYZ | RT | | HText, F1914, U |
| Biome | off | biome | RT | | HText, U |
| PingHUD | on | latency | RT | | HText, F1914, U |
| ArmorHUD | on | armor + durability | RT | | F1914Capture26, Version134HudProbe, U |
| Memory | off | JVM memory | RT | | HText, BgS, U |
| Direction | off | facing | RT | | HText, U |
| Speed | off | blocks/s | RT | | HText, U |
| Day | off | world day | RT | | HText, U |
| Time | off | world time | RT | | HText, U |
| Health | off | health | RT | | HText, UiCapture, U |
| Hunger | off | food | RT | | HText, U |
| XP | off | level | RT | | HText, U |
| Keystrokes | off | key overlay | RT | | NativeHudEditorProbe, F1914, U |
| CPS | off | clicks/s | RT | | HText, UiCapture, U |
| TexturePacks | off | active packs on HUD | RT | | Hud170Capture, U |
| Voice Chat | on | SVC status icon | RT | | Hud170Capture, Flick |
| Voice Chat Group | on | SVC group list | RT | | Hud170Capture, Flick |
| Potion Effects | on | active effects | RT | | HText, HLay, U |
| Chat | on | size, background, animation, timestamps, links | RT | | ChatHeadsCapture, ServerFeaturesCapture, NativeQualityProbe, U |
| Session Stats | off | Hypixel game stats | PRT | | F1914 |
| Bed Wars Height Limit | AO h | height limit | PRT | | F1914, U |
| Scoreboard | on | resize sidebar | RT | | HText, HLay, Flick, U |
| TabList | on | resize tab list | T | | NativeTabTweaksProbe, U |
| Lads Badge | on | badge on Lads players | R | | NC (U) |
| XaeroMinimap | off h | placeholder | - | G | LadsApiQa |
| Subtitles | off | subtitle control | T | | Flick, U |
| TitleTweaker | off | title position/size | RT | | NC (U) |
| ToastControl | off | toast control | T | | NC (U) |
| VanillaHUD | off | vanilla HUD elements | RT | | NC (U) |
| InventoryHUD | off | inventory on HUD | R | | NC (U) |
| ComboCounter | off | combo | R | | NC (U) |
| PvPInfo | off | accuracy/hits | R | | NC (U) |
| PotionCounter | off | pots/soups | R | | NC (U) |
| ItemTracker | off | pickup/drop feed | R | | NC (U) |
| Cooldowns | off | item cooldowns | R | | NC (U) |
| TPS | off | server TPS estimate | R | | NC (U) |
| SystemResources | off | CPU/RAM | R | | NC (U) |
| Playtime | off | session time | R | | NC (U) |
| CompassStrip | off | compass ribbon | R | | NC (U) |
| ViewAngles | off | yaw/pitch | R | | NC (U) |
| MouseTrail | off | mouse trail | R | | NC (U) |
| BlockCounter | off | blocks placed/left | R | | NC (U) |
| Protection | off | protection enchants | R | | NC (U) |
| DeathInfo | off | deaths, last coords | R | | NC (U) |
| Hearts | off | custom hearts | R | | NC (U) |
| HitIndicator | off | incoming hit arc | RT | | NC (U) |
| DamageIndicator | off | target health, numbers | RT | G | NC (U) |
| JumpReset | off | jump timing rating | RT | | NC (U) |
| MediaPlayer | off | Windows media info | RT | | NC (U) |
| HorseStats | off | horse stats | RT | G | NC (U) |
| PlayerCounter | off | players near | RT | G | NC (U) |
| TotemPopCounter | off | totem pops | RT | G | NC (U) |
| BlockInfo | off | looked-at block | RT | G | NC (U) |
| CustomText | off | own text with tokens | RT | | NC (U) |
| CustomShape | off | rectangle | RT | | NC (U) |
| CustomImage | off | own picture | RT | | NC (U) |
| PlayerHead | off | skin face | RT | | NC (U) |
| BlockAbove | off | block overhead | RT | | NC (U) |
| EntityCounter | off | loaded entities | RT | | NC (U) |
| ShaderPack | off | shader name | RT | | NC (U) |
| HeldItemLore | off | held item lore | RT | | NC (U) |
| DungeonMap | off | SkyBlock dungeon map | R | G | NC (U) |
| SkyBlockTimers | off | Dark Auction timer | R | G | NC (U) |
| Server HUD, 2, 3, 4 (4 modules) | off | server-driven HUD panels | RT | | NC (U shadow only) |
| Run Timer | off | minigame run timer | RT | | NC |

## Mechanic modules
| Module | Def | What | Hook | Gate | Check |
|---|---|---|---|---|---|
| ParticleCore | AO h | particle limits/culling | RT | | ParticleCoreCapture, U |
| EntityCulling | on h | skip hidden entities/BEs | RT | | NC (U) |
| BetterF3 | on | cleaner F3 | RT | | F3FovCapture, BetterF3Qa, U |
| Performance | off | performance preset/manager | PT | g | F1914, U |
| Threads | on | thread priorities | T | | NC (U) |
| Jasione | on h | enum values() allocation cut | - | | NC (U) |
| Async | off h | async ticking | T | | AsyncStressProbe, U |
| OptiFine189 | h | 1.8.9 only | - | | n/a on 26.4 |
| Exordium | off h | throttle HUD redraw | R | | NC (U) |
| Fullbright | off | brightness | RT | G | UiCapture, DynamicLightsCapture, U |
| Toggle Sprint & Sneak | on | toggle movement | RT | | SprintCapture, U |
| Zoom | on | FOV zoom + scroll | RT | | ZoomCapture, QaAreaA, U |
| Custom FOV | off | FOV per state | R | | F3FovCapture, U |
| SmoothHotbar | on | animated selector | R | | NC (U) |
| DynamicLights | on | held/entity light | T | | DynamicLightsCapture, U |
| Cloud Height | on | cloud altitude | R | | F1914, U |
| Hide Clouds | off | no clouds | R | | NC |
| Smooth Movement | off | 26.2 interpolation (26.3 fix) | T | | NC |
| Damage Tilt | on | hurt camera tilt | R | | Anim172Capture, U |
| LegacySwing | off | console swing | RT | | Anim, srv swing |
| VerticalBobbing | on | vertical view bob | RT | | NativeViewDistanceProbe, U |
| 1.7 Animations | on | old item animations | RT | | Anim, U |
| Item Physics | on | dropped item physics | RT | | ItemPhysicsCapture, Flick |
| Wavy Capes | on | cape cloth | PRT | | WorldCapture, EmoteCapture26, U |
| TNT Timer | on | fuse over TNT | RT | | WorldCapture, U |
| DynamicFPS | on | background/idle/battery profiles | PRT | | NativeDynamicFPSProbe, U |
| Nametags | on | nametag style, nicknames | RT | | NativeNametagConnectionProbe, ChatHeadsCapture, U |
| KillBanner | on | kill banners + sounds | RT | | KillBannerCapture, KillStreakCapture, U |
| Combo Sounds | off | combo hit sounds | RT | | SoundsQa, KillBanner191Qa, U |
| Crosshair Tweaks | on | crosshair designer | PRT | | NativeCrosshairProbe, HudInfoCapture, U |
| Cosmetics | on h | emotes + wearables | RT | | EmoteCapture26, U |
| ResourcePacks | AO h | pack screen + server packs | T | | Probe193Packs26, U |
| KeepUIOpen | off | menus stay on server close | PT | g | KeepUiProbe26, U |
| ShulkerBoxUtils | on | shulker previews | RT | G | NativeShulker(Parity)Probe, U |
| MouseTweaks | on | inventory drag/scroll | RT | G | MouseTweaksCapture, U |
| BorderlessFullscreen | AO h | borderless | R | | BorderlessProbe, U |
| SurvivalTweaks | on | survival QoL, boat view | T | g | NC (U) |
| StackRefill | on | refill hand stack | T | G | UiCapture, U |
| Freelook | off | free camera / snaplook | T | G | EmoteCapture26 (ref), QaTce1 look, U |
| ViewModel | off | hand position/scale | R | | NC (U) |
| Time Changer | off | client time | T | | NC (U) |
| Weather Changer | off | client weather | T | | NC (U) |
| Fog Customizer | off | fog distance/colour | R | g | NC (U) |
| LogPruner | off | delete old logs | - | | NC |
| NumericalEnchantments | off | arabic levels | R | | NC |
| ConfirmDisconnect | off | second click to leave | R | | NC |
| DropConfirmation | off | double press to drop | T | | NC |
| ScrollTweaks | off | invert / no-wrap scroll | T | | NC |
| AutoPerspective | off | 3rd person when riding | T | | NC |
| AutoBackup | off | zip world on close | - | | NC |
| Block Overlay | off | block outline style | RT | | NC (U) |
| Hit Color | off | entity hurt colour | PRT | | NC (U) |
| Damage Tint | off | low-health tint | T | | NC (U) |
| Glint Colorizer | off | enchant glint colour | RT | | NC (U) |
| Hide Mob Deaths | off | remove death anim | R | | NC |
| Mount Opacity | off | see-through mount | T | | NC |
| Hitboxes | off | hitbox style | RT | g | NC (U) |
| ColorSaturation | off | colour grading | R | | NC (U) |
| MotionBlur | off | frame blend | R | | NC |
| MenuBlur | on | blur behind menus | R | | NC (U) |
| HideFoliage | off | hide grass etc | R | g | NC (U) |
| ClearGlass | off | streakless glass | R | | NC |
| CustomSky | on | pack skies (OptiFine) | R | | NC (U) |
| Custom Item Textures | on | pack CIT | R | | NC (U) |
| ChunkAnimator | off | chunk fly-in | R | | NC (U) |
| Render Tweaks | on | shadows, lightning, bobber | R | | NC (U) |
| Overlays | on | fire/pumpkin/portal opacity | R | | Probe193Packs26, U |
| Totem Animation | on | totem pop size | R | | NC (U) |
| Dark Mode | off | dark containers | R | | NC (U) |
| Nametag Health | off | health after name | R | G | NC (U) |
| Oof Mod | off | hurt sound | RT | | NC (U) |
| Light Overlay | off | spawnable light levels | R | G | NC (U) |
| Loot Beams | off | beams on items | RT | G | NC (U) |
| Mob Overlay | off | mob highlight | RT | G | NC (U) |
| Mob Size | off | mob scale | RT | G | NC (U) |
| Item Despawn | off | despawn blink | RT | | NC (U) |
| UHC Overlay | off | big golden items | RT | | NC |
| Nick Hider | off | hide own name | RT | | NC (U) |
| Container QoL | off | 1.8.9 only, unavailable on 26.4 | - | | n/a on 26.4 |
| Unlimited Command Length | off | long commands | P | G | NC |
| Auto Text | off | key -> message/command | T | G | NC (U) |
| Slot Lock | off | lock slots | T | | NC (U) |
| Inventory Search | off | search containers | R | | NC |
| Inventory Move | off | walk in inventory | T | G | NC |
| Armor Swap | off | middle-click wear | T | G | NC |
| Survival Guards | off | mistake guards | T | | NC (U) |
| Breeding Timer | off | breed cooldown | T | G | NC (U) |
| Ender Chest Peek | off | last-seen ender chest | RT | G | NC |
| Draggable Server List | AO h | drag servers/worlds, columns | R | | ServerListQa26 (`srv`), U |
| Scrollable Tooltips | on | scroll long tooltips | R | | NC (U) |
| Crash Catcher | AO h | stay out of crash | T | | NC (U) |
| Keep Cursor Position | on | cursor across menu swap | R | | NC (U) |
| Sound Volumes | on | per-category volume | T | | NC (U) |
| GUI Scale | off | fractional scale | R | | NC (U) |
| Chunk Borders | off | coloured F3+G | R | | NC (U) |
| Bed Colors | off | bed recolour | R | | NC (U) |
| MLG Cobweb | off | cobweb helper | RT | G | NC (U) |
| Smooth Singleplayer | on | SP entity smoothing | T | | NC (U) |
| Instant Hotbar | AO h | same-frame slot swap | T | | InputProbe26 (ref only; verify), U |
| Offhand Key | off | separate offhand use | T | G | NC (U gate) |
| Mace / Pearl / Sword / Input Optimizer (4 modules) | AO h | input/combat timing | RT | | NC (U registry only) |
| Low Latency | off | frame latency cap | RT | | InputLatencyQa (soak, indirect) |
| Audio Engine | on | audio engine tweaks | T | | NC (U) ; SoundBreakProbe26 indirect |
| Rentities | AO h | cached entity renderer | R | | RenderProbe26 / RenderQa indirect; NC direct |
| Player LOD | on | cheap far players | R | | NC (U) |
| Sound Filters | off | muffle/reverb | T | | NC (U) |
| Mumble Link | off | positional audio link | T | | NC (U) |
| WorldEdit CUI | off | selection outline | PR | G | NC (U) |
| Container Sorting | off | sort by clicks | T | G | NC |
| Elytra Swap | off | hotkey swap | T | G | NC |
| Creative Fly Boost | off | fly speed | T | G | NC (U) |
| Link Preview | off | image preview on link | R | | NC |
| Schematic | off | ghost blueprint | R | G | NC |

## Server / Hypixel / other modules
| Module | Def | What | Hook | Gate | Check |
|---|---|---|---|---|---|
| PingView | on | numeric ping in tab | T | | NativeTabTweaksProbe, U |
| AutoReconnect | on | reconnect countdown | T | G | ServerFeaturesCapture, NativeReconnectProbe, U |
| IgnorePacketErrors | off | skip bad packets | P | | ServerFeaturesCapture |
| DiscordRPC | on | rich presence | T | | NC (U) |
| Social | AO h | friends, DM, invites, P2P | PT | | QaAreaA, QaProbe26 textui, P2PQa, ModSyncQa, SocialDriveQa, U |
| Server Control | on (locked) | server notifications/permissions | P | | ladsapi cmd, LadsApiQa, U |
| Quick Reconnect | on | Reconnect button | T | | NC (U) |
| XaeroWorldmap | off h | world map | R | G | NC |
| Server Notification Actions | off | clickable toasts | P | G | NC (U) |
| Hypixel mods (HypixelMods.module()) | off | Hypixel chat/game helpers | P | | HypixelQa, HypixelCapture, U |
| Quickplay | off | game join menu | R | | HypixelQa, `textui open quickplay`, U |
| Nick Detector | off | mark probable nicks | R | G | HypixelQa (ref), U |
| SkyBlock Suite | off | terminal solvers, map | R | G | NC (U) |
| TitleScreen | on | custom title | R | | QaProbe26 titlelayout/titlepanorama, U |
| Paperdoll | off | own model on HUD | R | | PaperDollProbe26, RaisedDollCapture |
| BetterResolution | off | render scale | R | | NativeRenderScaleProbe/ResolutionCapture (verify env), U |
| FarBlockEntities | on | far BE rendering | R | | NativeViewDistanceProbe |
| Raised | on | raise hotbar | R | | Raised26, RaisedDollCapture |
| AppleSkin | on | food/saturation | R | | FoodProbe, AppleSkinSyncCapture, U |
| EnhancedTooltips | on | ids, food, components | R | | NativeQualityProbe, NativeTooltips |
| EnhancedToolbars | on | durability bars | R | | NativeDurabilityProbe, U |
| JEI | h | recipe viewer (external) | - | | NC |
| ScalableLux | on h | light engine (external) | - | | NC |
| NotEnoughAnimations | h | animations | T | | NC (U) |
| BetterStats / ModernAdvancements / Resourcify (3) | off h | external-mod entries | - | | NC |
| Lithium / FerriteCore (2) | off h | placeholders | - | | NC |
| DisableNarrator | AO h | narrator off | - | | NativeNarrator, U |
| SignalLoss | on | packet-stall warning | PR | | NativeSignalLossProbe, U |
| Flashback Settings | h | replay settings | R | | FlashbackExportProbe, Version134ReplayProbe, U |
| BetterScreenshots | on | screenshot saving/GUI | T | | NativeScreenshotsProbe |
| Clumps | AO h | merge XP orbs (SP/LAN) | T | | NativeClumpsProbe, U |
| SkinLayers | on | 3D skin layers | R | | SkinLayersCapture |

## Non-module features
| Feature | Where | Check |
|---|---|---|
| Title screen, account card, panorama | C/client/title, V/gui/TitleExtrasScreen26 | titlelayout, titlerow, titlekey, titlepanorama, panoramaversion, account |
| Pause menu + Multiplayer options | V/gui/PauseMultiplayer | screen pause ; no assert |
| Lads/modules menu (tiles, list, drawer) | V/gui/LadsSettingsScreen26 | screen lads/settings, settings, uidlg/uirow, sweep |
| HUD editor | V/gui/DraggableHudScreen26 | hudedit, HudEditorQa, NativeHudEditorProbe |
| Keybinds screen | V/gui/LadsKeyBindsScreen | keyrow/keyverify |
| Friends / DM / party / sidebar | V/social/FriendsScreen26 | textui open friends/dm/sidebar/best/pin/party, friendso, dmshots |
| Invite toasts | Social | textui toasts accept/log, toast |
| Host screen, P2P, ModSync packs | V/social/{HostScreen26,HostPacks26,P2PHostState26,SocialBridge26} | textui open host, P2PCapture26 (two PCs), ModSyncQa |
| Account switcher | V/gui/AccountSwitcherScreen26 | account, session (partial) |
| Skin changer | V/gui/SkinChangerScreen | screen skins ; SkinLoadProbe ; upload NC |
| Server discovery / One server / Refresh | V/gui/{ServerDiscoveryScreen,OneServerScreen} | NC (AddServerProbe covers add) |
| World sources, folders, version switch | V/gui/{WorldSourcesScreen,FolderNav26,VersionSwitchScreen26} | WorldFoldersProbe ; version switch NC |
| Quit confirm, reconnect screens | V/gui/{QuitConfirmScreen26,Reconnect*} | NativeReconnectProbe ; quit confirm NC |
| Shader toggle | V/gui/ShaderToggleScreen26 | ShaderToggleQa26 (LADS_QA_SHADERTOGGLE) |
| Replays (Flashback) | V/gui/FlashbackScreens | FlashbackExportProbe |
| Screenshots manager + open key | ScreenshotViewer, ManageScreenshotsScreen | seedshots/assertshots/restoreshots, f2, screen screenshots |
| Emotes (wheel, key B) + cosmetics screen | V/cosmetics | EmoteCapture26 (LADS_QA_EMOTE) ; screen/equip NC |
| Capes, skin layers, local skins | V/embedded/capes, LocalSkins | SkinLoadProbe, SkinLayersCapture ; /capes NC |
| Loading screen / startup scenes | V/gui/LoadingLogo | qa/LoadingScreenCapture |
| Fast quit, welcome, update notice | V/feature/fastquit, welcome | FastQuitProbe26, NativeWelcomeProbe, updatenotice |
| LadsClientAPI server policy + API UI | V/ladsapi | ladsapi, ladsui (LadsApiUiQa26), pseudo |
| Anti-Ban gate | C/client/HypixelSafetyManager | sweep gate, `safety <module> [address]`, hudcheck, U |
| Network/nick/spectate/minigame world | Spectate26, MinigameWorld26 | NC |
| Embedded mods (capes, controlling, cushions, EMF, ETF, entityculling, fastipping, fixbookgui, hoveringhotbar, immediatelyfast, jade, ksyxis, lazyai, nbtac, playtime, quickpack, serverpingerfixer, tooltips) | V/embedded | EmbeddedModsProbe, EmbeddedNetworkProbe (load level) ; per-mod behaviour mostly NC |
| Performance layers (chunk priority, flush batching, MemoryGuard, parallel packs, map frames, BE baking, HUD texture) | V/feature, C/perf | `srv pipeline`, `srv memhog`, BakedBlockEntitiesProbe263, U ; others NC. Kill switches -Dlads.{reflex,rentities,memoryGuard,fastclose,fastpackscreen,parallelpacks,playerlod,smoothsp,hudTexture,flushBatch,fontWidthCache,quickpack,ebe,chunkPriority,zipIndexCache,packDiscoveryCache,parallelMipmaps,mapframes} |
| AntiInjectDetector, LogProbe, CoreCatalogExporter | V/feature | LADS_VERIFY_LOG_PROBE ; detector NC |

## Keybinds (V/feature/NativeKeyBindings.java unless noted)
| Key | Default | Check |
|---|---|---|
| zoom / modules | C / RShift | ZoomCapture ; `key`, `keypress` |
| quickplay, play_again, toast_accept, toast_deny, toggle_sprint, toggle_sneak, freelook, snaplook, elytra_swap, offhand_use | unbound | SprintCapture, textui toasts ; play_again, snaplook, elytra_swap, offhand_use NC |
| spectate_next/previous (Spectate26) | - | NC |
| emotes, emote.<id> (EmoteAnim26) | B / unbound | EmoteCapture26 |
| chat_peek, toggle_chat, lock_slot, auto_text.N (ChatTweaks26) | unbound | NC |
| stopwatch, stopwatch_reset (NativeHudInfo) | - | NImp |
| open screenshots (ScreenshotViewer), dynamicfps keys, hoveringhotbar up/down | - | NC |

## Commands
| Command | Where | Check |
|---|---|---|
| /capes | V/embedded/capes/Capes.java | NC |
| /signalloss reload, config reset, position | V/feature NativeSignalLossCommands | NC |
| /lads:social (chat click) | Social | QaAreaA chatlink |

## QA infrastructure
### In-game script runner: V/feature/QaProbe26.java
Env `LADS_QA_SCRIPT` / `-Dthelads.qaScript` = file, one command per line. Log `Lads 26.4 qa step i/n`, `Lads qa script END: N passed, M failed`. Stop file `<gameDir>/.lads-qa-stop`.
| Group | Commands |
|---|---|
| flow | wait, log, quit, cmd, chat, hold <input>, connect, disconnect, world, spworld, rmspworld, session, account |
| pictures/perf | shot, shotfast, f2, wintitle, fps start/stop [tag], jfr start/stop, heap, heapdump |
| UI | screen <none, title, pause, options, video, controls, multiplayer, friends, worlds, screenshots, lads/settings [module], language, sounds, skin, packs, createworld, mods>, gui, pointer, click, press, focus, widgets, keypress, bar, hudedit, toast, updatenotice, title*, settingsclick, settingstype |
| features | sweep [filter,gate], ladsapi, ladsui, settings, vanilla, sodium, import113, packs113, friendso, dmshots, seedshots/assertshots/restoreshots, textui ... |
| QaTce1Ext26 | module, key, bind, look, lookat, hold, fakeplayer, fakemove, mapzero, safety, state |
| QaAreaA (log `Lads qa areaA PASS,FAIL,NOT TESTABLE`) | modrow, pseudo, uidlg, uirow, screenrow, screenverify, hudrow, hudcheck, hudoff, keyrow, keyverify, chatlink |
| `srv` (ServerListQa26) | multiplayer, seed, columns, hover, click, press, drag, key, wheel, worlds..., mod <m> on/off/opt, memhog, swing, f3, look, spam, mouse, yaw, pipeline |

### Probes (V/ unless noted; env-activated; log `Lads <x> capture/probe PASS,FAILED`)
- Driver: NativeWorldVerification (`-Dthelads.verifyAutoWorld`).
- feature/*Capture, *Probe: ActionBar, AddServer, Anim*, Borderless, ChatHeads, Cheats, DynamicLights, F1914, F3Fov, Fixes, FlashbackExport, Hud170, HudFlicker, HudInfo, HudLayout, Hypixel, Inventory, ItemPhysics, Items, KeepUi, KillBanner*, KillStreak, MouseTweaks, Native{Durability,HudEditor,Improvements,KillBanner,NametagConnection,Narrator,OldAnimations,Quality,Reconnect,RenderScale,Request,SharedContent,Shulker,SignalLoss,Tooltips,ViewDistance,Welcome}, OldAnimations, P2P, ParticleCore, Probe193Packs26, QuietChannels, RaisedDoll, Renderer134, Resolution, ServerFeatures, ShaderToggle, SkinLayers, SkinLoad, SoundBreak, Sounds, Sprint, Ui, Version133/134*, World, WorldFolders, Zoom.
- Other: AsyncStressProbe, NativeClumpsProbe, NativeCrosshairProbe, NativeDynamicFPSProbe, BakedBlockEntitiesProbe263, FastQuitProbe26, AppleSkinSyncCapture, FoodProbe, PaperDollProbe26, Biome/LoadingScreenCapture, screenshot probes, NativeTabTweaksProbe, EmoteCapture26, EmbeddedMods/NetworkProbe, InputProbe26, RenderProbe26, InputLatencyQa, RenderQa, LogProbe.
- C/client: hud/{ActionBar,BetterF3,BgShadow,HudCover,HudEditor,HudLayout,HudText}Qa, social/{ModSync,P2P,SocialDrive}Qa, sound/SoundsQa, killbanner/KillBanner191Qa, FixesQa, ItemsQa, hypixel/HypixelQa, ladsapi/LadsApiQa.
- Not checked here: whether older probes still pass on 26.4 (some date from 1.13.x/1.21). Run each once for a pre-optimization baseline.

### Harness and tools
| Item | Notes |
|---|---|
| TheLadsLauncher.Verification | launches real game sandbox. Flags: --dir --script --settings --set-mods --show-mods --join --parse-log --renderer-step --modpack --install-pack --pack-smoke --mc1201/1211/12111 --title --zero-smp --external --api --expect-core-disabled |
| Env | LADS_VERIFY_{TIMEOUT_SEC,MIN_RAM,MAX_RAM,EXTRA_JVM,CORE_JAR,LAUNCHER_EXE,BOOST_JAR,BOOST_DIR,SCRIPT,SCRIPT_TEXT,SERVER,SERVER_WORLD,JOIN,FRESH_WORLD,KNOWN_FAILS,NO_BUILD,SILENT,SHADERS,SHADERPACK,RENDERER,PACKS,PERF_FPS/JFR/RD/SCENES/SECONDS/SIM/TERRAIN,P2P,CAPTURE_*}, LADS_QA_*, LADS_QA_TRUST_LOCAL, LADS_DIR, LADS_GLOBAL_DIR, LADS_SOCIAL_URL, LADS_SKIP_UPDATE |
| tools/ingame-drive.ps1 | real keys/clicks + screenshots (focus, key, type, click, shot, uia, waitwin) |
| Other tools | tools/ladsbench (FPS bench mod, 26.3 and 1.20.1 only: no 26.4), shader-toggle-e2e.ps1 (26.3/1.20.1), pack-qa-sweep/, MixinAudit.java, check-mixins.py, Test-{AutomaticUpdate,ReleaseSigning,UpdateBridge}.ps1, capture_window_check.ps1, Run-Benchmark.ps1 |
| Docs / python | docs/qa/HYPIXEL_CHECKLIST.md (manual); tests/ tiers 1-4 via Invoke-E2ETests.ps1 (TEST_INFRA.md, 166 tests); Run-E2ETests.ps1 looks stale (old paths) |
| Java unit tests | TheLadsCore/*/src/test: 352 *Test.java, 2217 @Test/@ParameterizedTest |

## Launcher (TheLadsLauncher/)
| Area | Code | Automated check |
|---|---|---|
| Pages: Home/Play (standard, Experiences), Accounts, Worlds, Servers, Friends, Modpacks, Skins, Profiles, Settings, Mods (installed/browse/packs/shaders/datapacks/settings), Logs, Files, Gallery | MainWindow.axaml(+partials), Views/ | layout/logic tests; `--preview-page` + other `--preview-*` for pictures; UIA via ingame-drive |
| Update + delta + signature + UpdateBridge | AutoUpdater.cs, UpdateBridge.cs, UpdateSignature.cs | xUnit + tools/Test-*.ps1, UpdateProbe/ |
| Launch, Java, Fabric API, mods, repair, crash, relaunch, orphaned game | Services/{LaunchService,JavaService,ModStateService,GameRepairService,CrashReporter,AutoRelaunchPolicy,OrphanedGame} | xUnit + Verification harness |
| Experiences / modpacks / Modrinth / CurseForge / mrpack / ModSync | ExperiencesService, Modpacks, PackContentService, ModSyncService | xUnit, --install-pack, --pack-smoke, --preview-modpacks |
| Boost agent, shared assets | StartupBoost, SharedAssets, boost/lads-boost.jar (TheLadsBoost/selftest) | xUnit + selftest; startup time manual |
| Friends, chat, media, Discord, deep links | Friends*, DiscordPresence, DeepLinkService | xUnit; live server flow manual |
| Accounts (MS/offline), switch pipe, protected storage | AuthService, MicrosoftAccountService, AccountSwitch* | xUnit; real MS login manual |
| Skins, worlds, servers, screenshots, logs share, import, controls, release notes, settings, translation | matching Services/ and Views/ | xUnit; media playback manual |
| Projects | TheLadsLauncher.Tests (xUnit: 106 *Tests.cs, 1011 Fact/Theory), .Verification, .UpdateBridge; `--test-services` (ServiceTestSuite) ; CI .github/workflows/release.yml builds and tests | |

## Gaps (no automated behaviour check) - cheapest check
| Gap | Cheapest check |
|---|---|
| ~40 static HUD modules (PvP set, HudExtras, info set) | one script: `module <n>` on for all, then `hudcheck` each (drawn box) + one `shot`; compare before/after pictures |
| Render-visual mechanics (ClearGlass, CustomSky, CIT, MotionBlur, MenuBlur, HideFoliage, overlays, totem, glint, block overlay, hitboxes, colour, LightOverlay, beams, mob overlay/size, ChunkAnimator) | fixed seed + tp scene; `module x on/off` + `shot` pair; pixel diff |
| FPS-sensitive renderers with no direct probe (Rentities, Player LOD, EntityCulling, Exordium, HUD texture) | A/B `shot` with -Dlads.<name> on/off + `fps start/stop`; entity-dense scene |
| Input features (DropConfirmation, ScrollTweaks, Inventory Move/Search, Armor/Elytra Swap, Sorting, Slot Lock, Offhand Key, optimizers, Low Latency) | `bind`/`key`/`hold` in spworld then `state`/`cmd data get`; may need new asserts, else ingame-drive |
| Tick features (Time/Weather Changer, AutoPerspective, AutoBackup, LogPruner, Crash Catcher, Auto Text, Breeding Timer) | short script + log line or file check (backup zip, pruned logs) |
| Anti-Ban after optimization | `sweep gate` + `safety <m>`; packet trace (ladstrace) against baseline for batching/hotbar/input changes |
| Screens: cosmetics, skins upload, discovery, version switch, commands, unbound keys | `screen`/`press` + `shot` + log grep |
| Embedded mods behaviour (EMF/ETF, ImmediatelyFast, quickpack, cushions, controlling) | resource-pack test scene + `shot`; log clean of mixin errors |
| Module state/config round trip | diff config JSON before and after optimization build |
| No 26.4 benchmark mod | `fps start/stop` in QaProbe26 on fixed scenes (LADS_VERIFY_PERF_*) |
