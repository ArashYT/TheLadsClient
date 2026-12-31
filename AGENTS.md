# Lads Client — Agent Guide

This file gives the local AI agent (OpenCode) context about this repository so you
can give it high-level instructions without naming files yourself.

## What this project is
- **TheLadsCore/** — A Fabric (Minecraft) mod in Java. Built with Gradle.
  - Build: `cd TheLadsCore && .\gradlew.bat build deploy -x test` (CRITICAL: You must include `deploy` so the Launcher gets the new jar, and `-x test` to skip broken cosmetics tests)
  - Output jar: `TheLadsCore/build/libs/` (and deployed to `C:/The Lads Client/mods/`)
- **TheLadsLauncher/** — A C# Avalonia desktop launcher (.NET). Builds to an .exe.
  - Build: `cd TheLadsLauncher && dotnet build`
  - Publish exe: `dotnet publish -c Release -r win-x64 --self-contained`

## Anti-Ban Rule (PERMANENT, owner 2026-10-18)

- The Lads Client must always have the **least possible chance of getting a player banned** on any server.
- Any feature that sends extra/unusual packets, clicks inventory slots with no screen open, automates input, or shows information the vanilla client would not (radar, container peek, reach) must be gated by `HypixelSafetyManager` server rules: OFF on servers that ban it AND on servers whose rules we don't know; allowed only in singleplayer/LAN, on our own servers, or on servers known to allow it.
- Players can re-enable a blocked module only per server, through the big red "use at your own risk" bypass warning screen. Never silently.
- Visual-only client-side features are fine everywhere. Every review (Claude, Antigravity, local AI) checks this rule.

## QA PC Rule (PERMANENT, owner 2026-11-10)

- Never run QA / in-game tests (game clients, test servers, `runClient`) on **Arash-HP**. It hosts the hub, servers and bots.
- Order: **Arash-Legion** first, **Arash-PC** second, then **Cyrax-PC** if both are unavailable.
- Arash-HP only as an absolute last resort when every other PC is offline, and then it must not hurt its performance: low priority, small heap, lowest settings, close it right after, and say so in the reply.

## How to work
- Explore the repo before editing; figure out the right files yourself.
- After Java changes, run the Gradle build to confirm it compiles.
- After C# changes, run `dotnet build` to confirm it compiles.
- Keep changes minimal and match surrounding code style.
- Do not delete files you did not create.

## Build prerequisites
- Java/Gradle for the mod (wrapper included: `gradlew.bat`).
- .NET SDK for the launcher.

## Patch Note Media Rule (PERMANENT, owner 2026-12-17)

Every patch note shows what changed when it can be seen: a before/after picture, or a short 60 fps clip (before/after or of the new thing). Internal-only fixes need none.

- Capture real gameplay on a QA PC (QA PC rule). Look at the frames before publishing.
- Client releases: make `x.mp4` (60 fps, Discord) plus animated `x.webp` (60 fps, GitHub; GIF cannot do 60 fps). Push both to the `patch-media` branch under `<version>/`, copy the png/mp4 to `C:\Servers\TheLadsBot\releases\images\<version>\`.
- In `docs/releases/<version>.md` put each on its own line: `![caption](https://raw.githubusercontent.com/ArashYT/TheLadsClient/patch-media/<version>/x.webp)`. GitHub shows it; the bot posts the matching local file (mp4 instead of webp) under the #changelog post. Both must exist BEFORE the note reaches `TheLadsBot\releases\`.
- Server notes: `![caption](images/<note-stem>/1.png)` as before (mp4 works too).

## Pack name in patch notes (PERMANENT, owner 2026-12-25)

- Patch notes (client, server, GitHub releases, Discord, site) call the 1.21.1 pack **Sunflower MC**. Never "Arash & Ryleigh", and never "private pack" / "private Experience". This includes picture captions and anything readable in the pictures and clips.

## Couple content stays private (PERMANENT, owner 2026-12-30)

- The cute couple content of Sunflower MC is only for Arash and Ryleigh. No patch note or other public post (client, server, GitHub releases, Discord, site, and the weekly Sunflower mod update) mentions or shows it.
- That covers: the "For Arash & his puppy" tagline, the server MOTDs and server icons, kiss / hug / holding hands / cuddle / couple features, keys and wheel entries, the "Hugs" scoreboard row, the heart pack icon, "together" pack text, and anything like it.
- In pictures and clips crop or blur it, and look at every frame. Never publish the owner's desktop. A change that is only couple content is left out of the note.

## Sunflower MC mod changes (PERMANENT, owner 2026-12-26)

Every time a mod is added to or removed from the Sunflower MC pack, all of this happens in the same turn, before release. Everything has to be a polished experience.

- The purple texture pack is expanded to the new mod (generator runs on rebuild; check it in game, fix misses by hand).
- Anything client-side that needs a server half is added to the server too; removed mods leave both sides.
- No issues with the mod: dependencies, overlap with mods already in the pack, client and server boot, the old world loads, the feature is seen in game.
- Key bundles (Omni Wheel on `G`, `ryleigh-keys`) are updated when the mod has keys.
- No interaction keybind collides with anything, vanilla and other interaction keys included.
- Loot is balanced (owner 2026-12-26): the pack is long-term, slow and steady progression. Check the mod's chest loot, mob drops, trades, recipes, food effects and advancement rewards; nerf anything overpowered (config, or the `ryleigh-balance` datapack) before it ships.
- Full checklist: `C:\Users\Administrator\Documents\Lads Client Extras\arash-ryleigh-pack\ADDING_MODS.md`.

## No visible QA windows (PERMANENT, owner 2026-12-26)

- Nothing started for QA or builds may put a console / terminal / PowerShell window on the desktop of any of the owner's PCs.
- Every `Start-Process` for java, cmd, bat, gradlew or python gets `-NoNewWindow` from a hidden parent (`-WindowStyle Hidden` can also hide the game window). Start scripts through `wscript` + `Run "...", 0` or a hidden scheduled task. A hidden PowerShell parent alone is not enough.
- After a launch check `pc.exe <pc> windows`: no terminal, no `...\LadsQA\...java.exe` title.
- Backstop on arash-pc and arash-legion: task `LadsQaConsoleHider` (`C:\LadsQA\tools\qa-console-hider.exe`, source `tools/qa-console-hider/`). It is a tool: never delete it in QA cleanups.

## Sunflower MC server: never interrupt play (PERMANENT, owner 2026-12-26)

- `C:\Servers\RyleighPrivate` is never stopped, restarted or changed in a way that needs a restart while a player is online.
- Every server update is queued through the gate: `C:\Servers\RyleighPrivate\tools\update-gate.ps1 -QueuePack <zip>` (also `-QueueJar <jar>`, `-Queue -Name <n> -Script <ps1>`, `-Status`). It applies at once when the server is empty, otherwise the moment the last player logs off (task `RyleighUpdateGate`).
- Never run `stop.ps1 -Force` or `sync-server.ps1` by hand to get around it. RCON reloads that kick nobody (`minimotd reload`, `tab reload`) are fine any time.
