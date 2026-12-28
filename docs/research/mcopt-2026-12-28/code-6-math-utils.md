# C6: math, core utilities, data structures, allocation patterns (26.4)

Paths are relative to `net/minecraft/` in the decompiled 26.4 tree. Nothing here was measured: every gain is reasoned or a guess. No profile, build or game was run.

## Headline

- This area is in good shape. Mojang has already rewritten much of it (array-based `StateHolder`, pooled `PoseStack`, array `SynchedEntityData`), and Lithium covers most of the rest.
- No finding here is worth a big frame-time win. The best are small allocation cuts in per-tick or per-ray code.
- The one finding I would do regardless of a profile is C6-01. Everything below C6-05 should wait until a JFR allocation profile (W5-04) shows it.
- Several larger items in my scope were already written up by others. They are listed under "Confirmed, owned by another report", with corrections.

## Findings

### C6-01 `isInWall` builds a stream for every living entity every server tick
- Where: `Entity#isInWall` (`world/entity/Entity.java:2343-2359`), called from `LivingEntity#baseTick` (`world/entity/LivingEntity.java:423`)
- Problem: each call allocates an eye `Vec3`, an `AABB`, an iterable with its cursor, a spliterator, a stream pipeline and a capturing lambda. It then checks only the few blocks the eye box touches (one Y layer, normally 1 to 4 for mobs up to about a block wide). The answer is nearly always "air". It runs for each living, server-side entity on each tick.
- Fix: `@Overwrite` or wrap `Entity#isInWall` with plain nested loops over the same `Mth.floor` bounds and one `MutableBlockPos`. Keep the x-fastest order, the `isAir` / `isSuffocating` / `joinIsNotEmpty` checks, and the early exit. Build `Shapes.create(eyeBb)` only when a block suffocates, as now. Switch `-Dlads.fastInWall=false`.
- Thread: server. It must stay there because it reads live blocks and decides damage.
- Already covered by: not by default. Lithium has `experimental.entity.block_caching.suffocation`, but `mixin.experimental=false` in its default config turns off the whole group. Stand down if someone enables it.
- Gain: low to medium with hundreds of mobs, near zero otherwise. Perhaps 0.05-0.1 ms per tick at 500 mobs (guess).
- Risk: low. Pure read, same order, no RNG, no packets. Mixin conflict only with Lithium's experimental option.
- Proof: 500 penned mobs on a flat world; JFR allocation share of `isInWall` and MSPT, on and off. Unit test comparing results at random positions around slabs, sand and glass.
- Ports: same idea likely on 1.21.11 and 1.21.1. UNVERIFIED; 1.8.9 is different code.

### C6-02 `VoxelShape.clip` allocates a box list for each block hit test
- Where: `VoxelShape#clip` (`world/phys/shapes/VoxelShape.java:163-182`), `findIndex` (`:159-161`), `AABB.clip` (`world/phys/AABB.java:312-332`); called from `BlockGetter` (`world/level/BlockGetter.java:74, 87, 89`)
- Problem: each non-empty shape on a ray allocates two or three `Vec3`, three capturing lambdas for the binary search, a `toAabbs()` list, one moved `AABB` per box, and a `double[1]`. Escape analysis may remove some of it, but the list and boxes pass through virtual calls.
- Ray sources: crosshair pick (`Entity.java:2091`), third-person camera (`client/Camera.java:315`), mob line of sight (`LivingEntity.java:3344`), explosion exposure (`world/level/ServerExplosion.java:93`), projectiles.
- Fix: mixin on `VoxelShape#clip`. Pass coordinates as primitives, and walk boxes with `forAllBoxes` or a cached box list per shape instance. Keep the same box order, the same `min + pos` additions and the same comparisons, since order decides ties. Switch `-Dlads.fastShapeClip=false`.
- Thread: render and server. If boxes are cached, publish them through a final or volatile holder; the existing lazy `faces` field shows how an unsafe cache goes wrong (`:202-219`).
- Already covered by: partly. Lithium `world.raycast` speeds up walking the blocks, and its `VoxelShapeSimpleCube` overrides `toAabbs` and `findIndex`, but neither it nor `VoxelShapeAlignedCuboid` overrides `clip` (checked in the 0.27.1 jar).
- Gain: low in normal play; medium for TNT chains and mob crowds (reasoned).
- Risk: medium. Hit positions feed game logic and reach what the client sends (block and face clicked), so results must match bit for bit. **Anti-ban: no packet or timing change allowed; a wrong face would be visible to a server.**
- Proof: millions of random rays against every block state's shapes, comparing hit position, face and `inside`. Then a 200-TNT blast, MSPT on and off.
- Ports: `VoxelShape` versions (1.20.1 and up). UNVERIFIED. Not 1.8.9.

### C6-03 `Enchantment.matchingSlot` streams a tiny list
- Where: `Enchantment#matchingSlot` (`world/item/enchantment/Enchantment.java:125-127`); callers `Enchantment.java:110, 531` and `EnchantmentHelper.java:143, 399, 497`
- Problem: a stream and a capturing lambda per enchantment, per equipped item, per equipment walk. `runIterationOnEquipment` (`EnchantmentHelper.java:151-155`) loops over all slots and is used by the per-tick `tickEffects` (called at `LivingEntity.java:416`) and other effect hooks.
- Fix: indexed loop over `definition.slots()`. A slot bitmask is not worth a new field. Switch `-Dlads.fastEnchantSlot=false`.
- Thread: server mostly; some client callers. Pure function.
- Already covered by: partly. Lithium `entity.equipment_tracking` skips enchantment ticking when nothing needs it; the other callers are not covered.
- Gain: low; matters only with many enchanted mobs or players (reasoned).
- Risk: very low.
- Proof: 200 zombies in enchanted armour fighting; JFR allocation share.
- Ports: 1.21 and up (data-driven enchantments). UNVERIFIED.

### C6-04 Gaussian helper built eagerly for every random source
- Where: `LegacyRandomSource` (`world/level/levelgen/LegacyRandomSource.java:14-15`), `XoroshiroRandomSource` (`world/level/levelgen/XoroshiroRandomSource.java:14`); compare the lazy version in `SingleThreadedRandomSource.java:12, 44-50`
- Problem: every entity and particle creates its own random source (`Entity.java:250`, `client/particle/Particle.java:39`). Each legacy one also carries an `AtomicLong` and a `MarsagliaPolarGaussian`. Most never ask for a gaussian. Seeding also goes through one shared atomic in `RandomSupport.generateUniqueSeed`.
- Fix: two separate parts.
  - Particles: redirect `RandomSource.create()` in `Particle` to `RandomSource.createThreadLocalInstance()` (`util/RandomSource.java:27-29`). It uses the same generator without the atomic.
  - Entities and positional sources: allocate the gaussian helper on first use. Its field is final, so this needs an access change, and `setSeed` must null-check it.
  - Switch `-Dlads.lightRandom=false`.
- Thread: render for particles; any thread for Xoroshiro.
- Already covered by: nobody. Lithium only has `alloc.chunk_random`. G4-04 proposes removing the atomic for entities too; see the note further down.
- Gain: low. A few short-lived objects per particle, and an uncontended atomic is cheap (reasoned).
- Risk: low for particles (random seed already, visual only). For the lazy gaussian the number sequence stays bit-identical, but Xoroshiro is worldgen code, so it needs a sequence test.
- Proof: same seed, mixed calls including `setSeed` between two gaussians, compared over 10 million draws. Particle storm for allocation rate.
- Ports: 1.20.1 and up likely. UNVERIFIED.

### C6-05 Translated text runs a regex even with nothing to fill in
- Where: `TranslatableContents#decompose` (`network/chat/contents/TranslatableContents.java:86-100`), `decomposeTemplate` (`:102-149`), pattern (`:53`)
- Problem: the first read of each new translatable component creates a matcher, a list builder and a scan. Results are cached per instance, but item names, tooltips and chat create new instances.
- Fix: if the template is non-empty and has no `%`, set `decomposedParts` to one literal part. An empty template must still give an empty list. Switch `-Dlads.fastTranslate=false`.
- Thread: any.
- Already covered by: nobody found.
- Gain: low (reasoned). It helps most when many tooltips or names are built at once, such as creative search.
- Risk: very low. Templates with `%` keep the vanilla path and its error handling.
- Proof: compare parts for every key in `en_us.json` and several other languages; microbenchmark; creative search index time.
- Ports: 1.20.1 and up likely. UNVERIFIED.

### C6-06 NBT keys are new strings on every load
- Where: `CompoundTag` loader (`nbt/CompoundTag.java:54-68`), `readString` (`:134-139`)
- Problem: `readUTF` creates a new `String` for keys such as `id`, `Pos` or `Count` in every tag. Copies then keep them alive in retained tags (block entity data, pending chunk data, custom data).
- Fix: look up short keys in a small fixed-size table and return the shared instance. The new string is still decoded, so this saves retained memory, not decode time. Do not use `String.intern()` and do not use an unbounded map: a server controls the keys. Switch `-Dlads.nbtKeyPool=false`.
- Thread: any, including IO and Netty. The table must tolerate races; losing one just misses a share.
- Already covered by: nobody. Lithium `alloc.nbt` and C2ME `opts.allocs` change the map type and `copy()` only.
- Gain: low; memory only. Most NBT dies young (reasoned).
- Risk: low. Keep the `NbtAccounter` charges exactly as they are, since they enforce size limits.
- Proof: heap dump after a long flight; count duplicate `String` bytes under `CompoundTag`.
- Ports: all versions have this shape. UNVERIFIED.

### C6-07 Player sensor runs three stream chains
- Where: `PlayerSensor#doTick` (`world/entity/ai/sensing/PlayerSensor.java:28-42`)
- Problem: filter, sort and collect all players, then filter twice more. Used by villagers, piglins, hoglins, goats and others. The default scan interval is 20 ticks (`Sensor.java:14`), so it is not hot per mob.
- Fix: plain loops into `ArrayList`s and a stable sort. Keep the evaluation order: `isEntityTargetable` does line-of-sight work. Keep list mutability the same. Switch `-Dlads.fastPlayerSensor=false`.
- Thread: server.
- Already covered by: nobody. Lithium's sensor work covers the tempting sensor only.
- Gain: low; only for villager halls or many players (reasoned).
- Risk: low if the order is kept.
- Proof: 200 villagers, MSPT and allocation share.
- Ports: 1.20.1 and up likely. UNVERIFIED.

### C6-08 Damage checks repeat component lookups
- Where: `ItemStack` (`world/item/ItemStack.java:422-452`); each lookup is `PatchedDataComponentMap#get` into `DataComponentPatch.getFromPatchAndPrototype` (`core/component/DataComponentPatch.java:161-166`)
- Problem: `isDamageableItem` does three component lookups, and each may probe the patch and then the prototype. `isStackable` can reach it twice. The most frequent caller is the durability bar for each drawn slot (`client/gui/GuiGraphicsExtractor.java:971`).
- Fix: in `isDamaged`, return false early if the `DAMAGE` component is absent or not positive, then run the vanilla check. `getDamageValue` clamps to 0, so a value of 0 or less can never count as damaged. Switch `-Dlads.fastDamaged=false`.
- Thread: render and server.
- Already covered by: nobody found. HudTexture already limits how often the hotbar is drawn.
- Gain: low (reasoned).
- Risk: low. A mod that injects into `isDamageableItem` would be skipped for undamaged items.
- Proof: every item, with damage unset, -1, 0, 1 and max; container screen frame time.
- Ports: 1.21.1 and up (components). UNVERIFIED.

### C6-09 Ticking sounds post an update every tick even when nothing changed
- Where: `SoundEngine#tickInGameSound` (`client/sounds/SoundEngine.java:226-256`)
- Problem: each ticking sound (minecarts, bees, elytra, ambient loops) allocates a `Vec3` and a lambda and queues a task with three OpenAL calls each tick. An idle or fixed source sends the same values again.
- Fix: remember the last volume, pitch and position per handle and skip when all are equal. The first update after a handle is created must always go through. Switch `-Dlads.soundDedup=false`.
- Thread: render posts, sound thread executes.
- Already covered by: nobody found. Our `AudioEngineMixin26` touches sound; I did not check it for overlap.
- Gain: low; about 20 updates per second per sound (reasoned).
- Risk: low. A sound mod that sets channel values itself could rely on the refresh.
- Proof: 50 minecarts; sound-thread task count.
- Ports: UNVERIFIED.

### C6-10 String writes go through a temporary buffer
- Where: `Utf8String#write` (`network/Utf8String.java:35-55`)
- Problem: allocates a buffer sized for the worst case, encodes into it, writes the length, then copies.
- Fix: compute the byte length first (`ByteBufUtil.utf8Bytes`), check the limit, write the length, then encode straight into the output. Switch `-Dlads.directUtf8=false`.
- Thread: Netty and main.
- Already covered by: nobody found. Krypton is not shipped on 26.4.
- Gain: very low on the client; low on a host with many players. Netty pools the buffer (reasoned).
- Risk: **touches outgoing packets, so flag for anti-ban.** Bytes must be identical, including broken surrogates. My advice is to skip this on the client.
- Proof: byte comparison with random strings, including lone surrogates.
- Ports: UNVERIFIED.

### C6-11 Small GZIP buffers for `.dat` files
- Where: `NbtIo#createDecompressorStream` (`nbt/NbtIo.java:43-45`), `createCompressorStream` (`:47-49`)
- Problem: the GZIP streams use the JDK default 512-byte buffers. The file side is already buffered (`:31-41`, `:75-83`), so the cost is extra native calls, not extra disk reads.
- Fix: pass 8192. Switch `-Dlads.nbtGzipBuffer=false`.
- Thread: server or IO pool.
- Already covered by: nobody found. C2ME handles chunk files, not these.
- Gain: very low: microseconds per file (guess). Only worth it alongside the async save work.
- Risk: very low. Compressed bytes could differ; the content cannot.
- Proof: time reading and writing a 1 MB player file.
- Ports: UNVERIFIED.

### C6-12 Small stream clean-ups to bundle
- Where / Problem / Fix:
  - `client/player/LocalPlayer.java:1115`: the auto-jump check flattens collision shapes through a stream. Only when auto-jump is on. Replace with a loop. **It drives movement, so the result must be identical (anti-ban).**
  - `client/renderer/blockentity/BeaconRenderer.java:51`: one stream and list per beacon per frame. Replace with a loop.
  - `server/level/DistanceManager.java:107`: one `anyMatch` per released ticket. Replace with a loop.
- Thread: render / render / server.
- Already covered by: nobody found.
- Gain: very low each (reasoned).
- Risk: very low, except the auto-jump one: leave it alone unless a profile shows it.
- Proof: JFR allocation only; none would show in FPS.
- Ports: UNVERIFIED.

## Confirmed, owned by another report

I checked these in the source. Implement them from the named finding, not from here.

| Topic | Owner | What the source shows |
|---|---|---|
| Player `.dat`, stats and advancements saved on the server thread | G5-05, W6-30 | Confirmed: `world/level/storage/PlayerDataStorage.java:33-47`, called at `server/players/PlayerList.java:296-305`. Vanilla has a pattern to copy: `SavedDataStorage.scheduleSave` encodes on-thread, then writes on `Util.ioPool()` through a chained future (`world/level/storage/SavedDataStorage.java`, about `:148-190`). Must wait for the pending write before loading the same player. |
| `SectionPos` allocated per tracked entity per tick | G4-07 | Confirmed: `server/level/ChunkMap.java:1200`. It is stored at `:1208`, so the JIT cannot always remove it. Compare section coordinates with the old value before allocating. |
| Atomic random for entities and particles | G4-04 | Generators match. The non-atomic one also drops the cross-thread crash check, so a mod misusing `entity.random` would corrupt it silently. I would limit it to particles. |
| Path finder streams | G4-09 | Confirmed: `world/level/pathfinder/PathFinder.java:56-57, 79, 128-134`. Keep the same collection types: their iteration order can decide ties. |
| `StateHolder` neighbour tables and linear key scan | G4-11 | Confirmed: `world/level/block/state/StateHolder.java:23, 69-77, 107-128`. The scan is an identity check over a handful of keys, so I expect no speed gain from an index. |
| Boxed chunk sorting when sending | G1-10 | Confirmed: `server/network/PlayerChunkSender.java:90-104`. The two branches may break ties differently, so preserve each one's order. |
| Component map hash and equality | G4-13, W7-06 | Confirmed: `core/component/PatchedDataComponentMap.java:233-240`. I found hash callers to be rare. |
| Sidebar and tab list rebuild | C4-12 | Confirmed: `client/gui/Hud.java:675-696`, `client/gui/components/PlayerTabOverlay.java:96-98, 117-153`. |

## Claims checked from web-5 and web-8

Web-5 gives line numbers that do not match this tree. The table gives the right ones.

| Claim | Verdict | Evidence |
|---|---|---|
| W5-08 sine table, `atan2`, `invSqrt`, `floor`, `getSeed` are fine or covered | CONFIRMED, lines wrong | `util/Mth.java:31-36, 56, 60, 70-74, 319-324, 383, 432-436`. Lithium replaces `SIN`, `sin` and `cos` with a compact table. |
| W5-08 `SimpleBitStorage` uses multiply instead of divide, plus range checks | CONFIRMED, line wrong | `util/SimpleBitStorage.java`, about `:267-274`. Lithium `chunk.no_validation` removes the checks. |
| W5-08 Lithium covers NBT | PARTLY | Map type only, not key strings (C6-06). |
| W5-09 leftover `values()` clones, covered only by Lithium | PARTLY | Sites are real, but our own `EnumValuesHook` / `EnumValuesRewriter` cover them too. |
| W5-10 JOML flags would reach game logic | CONFIRMED | `world/item/CrossbowItem.java:116-154`, `world/entity/Entity.java:2053-2054`, `world/phys/AABB.java:235, 508`, `world/phys/Vec3.java:75, 321`. Keep them off. |
| W5-11 atomic random; vertex temporaries | CONFIRMED | `LegacyRandomSource.java:41-49`; `com/mojang/blaze3d/vertex/VertexConsumer.java:70-139`. |
| W8-01 FerriteCore still has work to do | PARTLY | Empty component patches are already shared in vanilla (`PatchedDataComponentMap.java:22-30`), and neighbour data is array-based. Byte savings not checked. |
| W8-03 atlas sprites keep a native copy | CONFIRMED | `client/renderer/texture/SpriteContents.java:55-56, 84, 92`. Readers that block freeing them: `:227, 241-250, 292`. |
| W8-04 decoded sounds never evicted | CONFIRMED | `client/sounds/SoundBufferLibrary.java:23, 29-30, 60-61`. |
| W8-05 a `ThreadingDetector` per container | CONFIRMED; the 130 B figure is unmeasured | `world/level/chunk/PalettedContainer.java:29-36`, `util/ThreadingDetector.java`. |
| W8-06 light arrays are 2048 bytes | CONFIRMED | `world/level/chunk/DataLayer.java:13, 86-88, 98`. |
| W8-08 packet decompression copies and allocates | CONFIRMED | `network/CompressionDecoder.java:25-84`. Receive only, so nothing sent changes. |
| Chat cap 100, sample logger 240, encoder cache 512 | CONFIRMED | `client/gui/components/ChatComponent.java:49`, `LocalSampleLogger.java:15`, `core/component/DataComponents.java:116`. |
| `PoseStack` pools poses; synced data is an array; the wrong-thread exception is shared | CONFIRMED | `PoseStack.java:20-79`, `network/syncher/SynchedEntityData.java:48-68`. |

## Looked at and dropped

- **`RegistryOps` created per packet or save:** in 26.4 it is a two-field object with no lookup cache (`resources/RegistryOps.java:15-29`), so reusing it gains nothing.
- **`EncoderCache`:** hashes the value and copies the tag on each hit (`util/EncoderCache.java`), but the copy is needed because tags are mutable, and it only helps saves and hashing.
- **`DataComponentPatch` encoder:** walks a tiny map three times. The delimited codec that builds a wrapper per call is used at only one place (`ItemStack.java:126`).
- **Data structures already fine or covered by Lithium:** `Direction`, `BlockPos.betweenClosed`, `ClassInstanceMultiMap`, `SortedArraySet`, `CrudeIncrementalIntIdentityHashBiMap`, `IdMapper`, `NonNullList`, shape joins and merging.
- **Registries and tags:** `Holder.is(TagKey)` is one hash set lookup. `MappedRegistry.getResourceKey` creates two `Optional`s, but I found no hot caller.
- **Text:** `Component.getString`, `String.format`, `toLowerCase`, and exceptions as control flow have no hot use that I found. `MutableComponent` creates an empty `ArrayList` per instance, which is cheap; `getSiblings()` hands it out, so changing it is unsafe.
- **`FormattedBidiReorder`:** builds a full bidi layout per call (`client/resources/language/FormattedBidiReorder.java:16-31`), but the result is cached per component.
- **Profiler zones when off, `Util.getNanos`, `Util.memoize`:** no action.
- **Attributes:** `AttributeInstance` caches its value behind a dirty flag.

## What I read and what I did not

- **Read, fully or in the relevant parts:** the math, shape, random, container, state, component, NBT, codec, text and profiler classes named above, plus their callers by grep.
- **Checked in jars:** Lithium 0.27.1 mixin list, default config and shape classes; BadOptimizations 3.0.2 mixin list; C2ME mixin names for math, allocations, chunk IO and serializer, with signatures only for the allocation ones.
- **Not checked:** `HashOps`, `StringDecomposer` beyond its method list, the rest of `FriendlyByteBuf`, most C2ME method bodies, object sizes in bytes, and whether the JIT already removes any given allocation.
- **Ports:** I read only the 26.4 source. Every port note is UNVERIFIED.

## Ranked top 10

| # | ID | Gain | Risk | Effort |
|---|---|---|---|---|
| 1 | C6-01 `isInWall` loop | Low-medium with many mobs | Low | S |
| 2 | C6-02 `VoxelShape.clip` | Low; medium in explosions | Medium | M |
| 3 | C6-03 `matchingSlot` loop | Low | Very low | S |
| 4 | C6-04 particle random and lazy gaussian | Low | Low | S |
| 5 | C6-05 translation without regex | Low | Very low | S |
| 6 | C6-06 shared NBT keys | Low, memory only | Low | S |
| 7 | C6-08 early exit in `isDamaged` | Low | Low | S |
| 8 | C6-07 player sensor loops | Low | Low | S |
| 9 | C6-09 skip unchanged sound updates | Low | Low | S |
| 10 | C6-11 larger GZIP buffers | Very low | Very low | S |

C6-10 and C6-12 are left out on purpose: too little gain, and C6-10 plus the auto-jump part of C6-12 touch what the client sends.
