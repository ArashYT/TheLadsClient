# Lads Speed: contract for the feature groups

Methods by vancevoj (Antimatter), rebuilt here with his permission. Minecraft 26.4 / 26.4.1 only.

**Own code, his method.** Study what he does and why, then write our own implementation with our own names and structure.
Never paste or translate his files line by line.

## Where things go
| What | Where |
|---|---|
| Helpers | `speed/<group>/` (package `com.thelads.core.v26_2.speed.<group>`) |
| Mixins | `speed/<group>/mixin/`, listed in `"client"` of `theladscore.v26_4.speed.<group>.mixins.json` |
| Minecraft-free logic and its tests | `common`, `com.thelads.core.perf.speed.<group>` |

Groups: `ui join quit mema memb boot pacing` (phase 1), `sima simb tick light wga wgb chunks` (phase 2), `enta entb gui text part gpua gpub frame` (phase 3). Only touch your own group's folders and its one mixin config. `SpeedFeature`,
`SpeedMixinPlugin`, `fabric.mod.json` and the settings page are finished: every feature is already registered there.
Nothing but mixins (and their accessors) in the `mixin` package; helper classes there crash when loaded.

## Tag every mixin
```java
@SpeedMixin(feature = "ui.snappy", rivals = {"sodium"})
@Mixin(TitleScreen.class)
public abstract class SnappyTitleMixin { ... }
```
The plugin reads the tag from the class file. No tag or an unknown id: the mixin is left out and an error is logged (accessors and
invokers need the tag too). It is also left out when Antimatter is installed, `-Dlads.speed=false` is set, the feature was off at
the start, or one of `rivals` (mod ids: `lithium c2me scalablelux moonrise sodium immediatelyfast ferritecore modernfix` ...)
is installed. One feature per mixin class. Lads embeds some mods inside its own jar: those have no mod id, so check by hand that
your target is not already changed by an embedded or an older Lads mixin.

## Read the switch
- `SpeedFeature.UI_SNAPPY.on()` in the injected code, every time: one volatile read. False means: do exactly what vanilla does.
- `SpeedFeature.X.atStart()` only for methods that change how data is stored. It never changes in a session, so old and new layouts
  cannot mix; `fail()` does not change it either, so keep reading what you already stored.
- Do not assume your mixin is applied: `defaultRequire` is 0, rivals exist, and the class cache may be one start behind.

## Self-check and fail
Wrap new logic so an error ends in vanilla behaviour: `catch (Throwable t) { SpeedFeature.fail(SpeedFeature.X, t); }`, then call the
original. `fail` switches the feature off for the session and logs it once. Where a wrong result is possible, compare with
vanilla's result a few times and `fail` on a difference. Anything written to disk needs a version key and a check on read.

## Injected members
Every injected method, field and `@Unique` member is named `lads$speed$<group>$<what>`. Two mixins on one class with the same
member name conflict silently. Prefer `@WrapOperation` / `@Inject` to `@Redirect`; no `@Overwrite`.

## Anti-ban (permanent rule)
`ui.instantKeys`, `ui.prewarm`, `join.fastExit`, `join.firstView`, `pacing.mouseResample` and `pacing.mouseLate` change what or
when the client sends. Their `on()`
includes the server gate `LadsSpeedNetwork`: false in the menus, on banned and on unknown servers. Ask `on()` at the moment of
acting, never store it. If another method turns out to change packets, their order or timing, do not ship it: report it, so it
gets the `network` flag.

## Switches for testing
`-Dlads.speed=false`, `-Dlads.speed.<id>=true|false` (ids as in `SpeedFeature`). Player switches: Performance > Lads Speed.
