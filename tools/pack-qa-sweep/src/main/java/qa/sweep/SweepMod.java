package qa.sweep;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Crash-hunting sweep over every item, block, entity and a few screens. Active only with -Dladsqa.sweep=1.
 * A script thread drives the client; every step is written to ladsqa/progress.txt first, so the watchdog
 * (watchdog.ps1) can name the culprit of a crash or hang, add it to ladsqa/skip.txt and restart.
 */
public class SweepMod implements ClientModInitializer {
    private static final String WORLD = "ladsqa-sweep";
    private static final int SPAWN_Y = -60;

    private final Minecraft mc = Minecraft.getInstance();
    private volatile long ticks;
    private volatile long frames;
    private volatile String key = "startup";
    private Path dir;
    private Writer progress, done, events;
    private final Map<String, Integer> errorSeen = new ConcurrentHashMap<>();
    private final Set<String> doneKeys = new HashSet<>();
    private Set<String> only;
    /** ids that crashed (never batched or used again) and batch keys that must be halved */
    private final Set<String> bad = ConcurrentHashMap.newKeySet(), split = new HashSet<>();
    private Writer badFile;
    private int shard = 0, shards = 1;
    private final BlockPos origin = new BlockPos(0, SPAWN_Y, 0);
    private final BlockPos target = new BlockPos(0, SPAWN_Y, 2);

    private interface Body { void run() throws Exception; }

    private record Task(String key, String id, Body body) {}

    @Override
    public void onInitializeClient() {
        if (!"1".equals(System.getProperty("ladsqa.sweep"))) return;
        ClientTickEvents.END_CLIENT_TICK.register(c -> ticks++);
        WorldRenderEvents.END.register(c -> frames++);
        Thread t = new Thread(this::script, "ladsqa-sweep");
        t.setDaemon(true);
        t.start();
    }

    // ---------------------------------------------------------------- script

    private void script() {
        try {
            open();
            join();
            prepareWorld();
            List<Task> tasks = on(this::buildTasks);
            event("COUNT", "total=" + tasks.size() + " already=" + doneKeys.size());
            for (Task task : tasks) {
                if (doneKeys.contains(task.key)) continue;
                run(task);
            }
            key = "finished";
            step("finished");
            Files.writeString(dir.resolve("finished"), "ok");
            mc.execute(mc::stop);
        } catch (Throwable t) {
            event("FATAL", t.toString());
            t.printStackTrace();
            Runtime.getRuntime().halt(4);
        }
    }

    private void open() throws IOException {
        dir = FabricLoader.getInstance().getGameDir().resolve("ladsqa");
        Files.createDirectories(dir);
        String s = System.getProperty("ladsqa.shard", "0/1");
        shard = Integer.parseInt(s.split("/")[0]);
        shards = Integer.parseInt(s.split("/")[1]);
        for (String file : new String[] {"done.txt", "skip.txt"}) {
            if (Files.exists(dir.resolve(file))) {
                for (String line : Files.readAllLines(dir.resolve(file))) doneKeys.add(line.trim());
            }
        }
        for (String line : readLines("skip.txt")) {
            String[] p = line.trim().split(":", 2);
            if (p.length == 2 && Set.of("items", "blocks", "quick").contains(p[0])) bad.add(p[1].replaceAll("#[0-9]+$", ""));
        }
        bad.addAll(readLines("bad.txt"));
        split.addAll(readLines("split.txt"));
        String onlyFile = System.getProperty("ladsqa.only");
        if (onlyFile != null && !onlyFile.isEmpty()) {
            only = new HashSet<>();
            for (String line : Files.readAllLines(Path.of(onlyFile))) if (!line.isBlank()) only.add(line.trim());
        }
        progress = writer("progress.txt");
        done = writer("done.txt");
        events = writer("events.txt");
        badFile = writer("bad.txt");
        captureErrors();
        step("boot");
    }

    private List<String> readLines(String name) throws IOException {
        Path f = dir.resolve(name);
        return Files.exists(f) ? Files.readAllLines(f) : List.of();
    }

    private Writer writer(String name) throws IOException {
        return Files.newBufferedWriter(dir.resolve(name), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private synchronized void write(Writer w, String line) {
        try {
            w.write(line + "\n");
            w.flush();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private void step(String step) {
        write(progress, System.currentTimeMillis() + "\t" + key + "\t" + step);
    }

    private void event(String type, String text) {
        write(events, type + "\t" + key + "\t" + text.replace('\n', ' ').replace('\t', ' ').replace('\r', ' '));
    }

    private void captureErrors() {
        AbstractAppender appender = new AbstractAppender("ladsqa", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent e) {
                boolean error = e.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.ERROR);
                boolean warnThrown = e.getLevel() == org.apache.logging.log4j.Level.WARN && e.getThrown() != null;
                if (!error && !warnThrown) return;
                String msg = e.getLoggerName() + ": " + e.getMessage().getFormattedMessage();
                Throwable t = e.getThrown();
                if (t != null) {
                    StringBuilder b = new StringBuilder(msg).append(" | ").append(t);
                    StackTraceElement[] st = t.getStackTrace();
                    for (int i = 0; i < Math.min(8, st.length); i++) b.append(" @ ").append(st[i]);
                    msg = b.toString();
                }
                if (msg.length() > 1500) msg = msg.substring(0, 1500);
                // one line per distinct message, plus one per further key up to 5
                String sig = msg.replaceAll("[0-9]+", "#");
                if (sig.length() > 160) sig = sig.substring(0, 160);
                int n = errorSeen.merge(sig, 1, Integer::sum);
                if (n <= 5) event("ERROR", msg);
                else if (n == 100 || n == 1000 || n == 10000) event("REPEAT", n + "x " + sig);
            }
        };
        appender.start();
        org.apache.logging.log4j.core.Logger root = (org.apache.logging.log4j.core.Logger) LogManager.getRootLogger();
        root.addAppender(appender);
    }

    // ---------------------------------------------------------------- threading

    private <T> T on(Supplier<T> s) {
        try {
            return mc.submit(s).get(170, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void client(Runnable r) {
        on(() -> {
            r.run();
            return null;
        });
    }

    private void server(Consumer<ServerPlayer> c) {
        MinecraftServer s = mc.getSingleplayerServer();
        try {
            s.submit(() -> c.accept(s.getPlayerList().getPlayers().get(0))).get(170, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void ticks(int n) throws InterruptedException {
        long end = ticks + n;
        while (ticks < end) {
            checkAlive();
            Thread.sleep(3);
        }
    }

    private void frames(int n) throws InterruptedException {
        long end = frames + n;
        long limit = System.currentTimeMillis() + 4000;
        while (frames < end && System.currentTimeMillis() < limit) Thread.sleep(2);
    }

    private boolean joined;

    private void checkAlive() {
        if (joined && (mc.level == null || mc.getSingleplayerServer() == null)) {
            // a transfer between dimensions never nulls the level, so this is a kick or a crash-to-title
            try {
                Thread.sleep(3000);
            } catch (InterruptedException ignored) {
            }
            if (mc.level == null) {
                Screen s = mc.screen;
                event("DISCONNECT", s == null ? "no screen" : s.getClass().getName() + " " + s.getTitle().getString());
                Runtime.getRuntime().halt(3);
            }
        }
    }

    // ---------------------------------------------------------------- world

    private void join() throws InterruptedException {
        while (!on(() -> mc.getOverlay() == null && mc.screen != null)) Thread.sleep(500);
        Thread.sleep(5000);
        boolean started = false;
        long limit = System.currentTimeMillis() + 900_000;
        int calm = 0;
        while (System.currentTimeMillis() < limit) {
            Thread.sleep(1000);
            if (on(() -> mc.level != null && mc.player != null && mc.getOverlay() == null)) {
                pressThrough();
                if (on(() -> mc.screen == null)) {
                    if (++calm >= 5) {
                        joined = true;
                        return;
                    }
                } else if (++calm > 20) {
                    client(() -> mc.setScreen(null));
                }
                continue;
            }
            Screen screen = on(() -> mc.screen);
            if (!started && screen != null && (screen instanceof TitleScreen || screen.getClass().getName().toLowerCase().contains("title"))) {
                started = true;
                step("create-world");
                client(this::createWorld);
            } else if (!started) {
                if (!pressThrough()) client(() -> mc.setScreen(new TitleScreen()));
            } else {
                pressThrough();
            }
        }
        throw new IllegalStateException("no world after 15 min, screen=" + on(() -> String.valueOf(mc.screen)));
    }

    private boolean pressThrough() {
        return on(() -> {
            Screen s = mc.screen;
            if (s == null || s instanceof TitleScreen) return false;
            for (GuiEventListener child : s.children()) {
                if (child instanceof AbstractButton b && b.active) {
                    String text = b.getMessage().getString().toLowerCase();
                    if (text.startsWith("proceed") || text.startsWith("i know what") || text.equals("yes") || text.equals("continue")) {
                        b.onPress();
                        return true;
                    }
                }
            }
            return false;
        });
    }

    private void createWorld() {
        mc.options.pauseOnLostFocus = false;
        if (mc.getLevelSource().levelExists(WORLD)) {
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.setScreen(new TitleScreen()));
            return;
        }
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.NORMAL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1211L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    private void command(String command) {
        server(p -> p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), command));
    }

    private void prepareWorld() throws InterruptedException {
        step("prepare");
        for (String rule : new String[] {"doDaylightCycle false", "doMobSpawning false", "doWeatherCycle false", "mobGriefing false",
                "doFireTick false", "keepInventory true", "sendCommandFeedback false", "doTraderSpawning false", "disableRaids true",
                "randomTickSpeed 0", "doImmediateRespawn true", "announceAdvancements false", "doPatrolSpawning false",
                "doInsomnia false", "doWardenSpawning false"}) {
            command("gamerule " + rule);
        }
        command("time set 6000");
        command("weather clear");
        String rate = System.getProperty("ladsqa.tickrate");
        if (rate != null) command("tick rate " + rate);
        client(() -> {
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(3);
            mc.options.simulationDistance().set(5);
            mc.options.framerateLimit().set(120);
            mc.options.enableVsync().set(false);
        });
        ticks(20);
        reset();
        ticks(20);
    }

    /** Puts player, inventory and the small test platform back. */
    private void reset() throws InterruptedException {
        client(() -> {
            if (mc.screen instanceof DeathScreen) mc.player.respawn();
            if (mc.screen != null) {
                if (mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen) mc.player.closeContainer();
                mc.setScreen(null);
            }
            mc.options.keyUse.setDown(false);
            mc.options.keyAttack.setDown(false);
            if (mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.player.getInventory().selected = 0;
        });
        server(p -> {
            MinecraftServer s = p.server;
            ServerLevel level = s.overworld();
            if (p.isSleeping()) p.stopSleeping();
            p.stopRiding();
            p.ejectPassengers();
            if (p.gameMode.getGameModeForPlayer() != GameType.CREATIVE) p.setGameMode(GameType.CREATIVE);
            p.getInventory().clearContent();
            p.removeAllEffects();
            p.setHealth(p.getMaxHealth());
            p.clearFire();
            p.getFoodData().setFoodLevel(18);
            p.getCooldowns().tick();
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
            p.containerMenu.broadcastChanges();
            if (p.level() != level || p.position().distanceToSqr(0.5, SPAWN_Y, 0.5) > 0.04) p.teleportTo(level, 0.5, SPAWN_Y, 0.5, 0f, 0f);
            for (Entity e : level.getEntities((Entity) null, new AABB(origin).inflate(48), e -> !(e instanceof Player))) e.discard();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 6; z++) {
                    for (int y = -1; y <= 3; y++) {
                        pos.set(x, SPAWN_Y + y, z);
                        Block want = y < 0 ? Blocks.STONE : Blocks.AIR;
                        if (!level.getBlockState(pos).is(want)) level.setBlock(pos, want.defaultBlockState(), 2 | 16);
                    }
                }
            }
        });
    }

    // ---------------------------------------------------------------- tasks

    private List<Task> buildTasks() {
        String[] phases = System.getProperty("ladsqa.phases", "bulkitems,bulkblocks,entities,screens,quick,items,blocks").split(",");
        CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(), true, mc.level.registryAccess());
        List<Task> all = new ArrayList<>();
        for (String phase : phases) {
            List<Task> list = new ArrayList<>();
            switch (phase) {
                // one batch renders 40 stacks in every display context
                case "bulkitems" -> batches(list, "bulk:items:", stacks(), 40, Entry::id, this::renderBatch);
                // full per-step test for one item of every mod + item class + block class
                case "items" -> {
                    for (Item item : representatives(false)) {
                        String id = BuiltInRegistries.ITEM.getKey(item).toString();
                        if (!bad.contains(id)) list.add(new Task("items:" + id, id, () -> item(item.getDefaultInstance(), true)));
                    }
                }
                case "blocks" -> {
                    for (Item item : representatives(true)) {
                        String id = BuiltInRegistries.ITEM.getKey(item).toString();
                        if (!bad.contains(id)) list.add(new Task("blocks:" + id, id, () -> block((BlockItem) item)));
                    }
                }
                case "bulkblocks" -> {
                    List<Entry> blocks = new ArrayList<>();
                    Set<Block> seen = new HashSet<>();
                    for (Item item : BuiltInRegistries.ITEM) {
                        if (item instanceof BlockItem b && seen.add(b.getBlock())) {
                            blocks.add(new Entry(BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString(), "", item.getDefaultInstance()));
                        }
                    }
                    batches(list, "bulk:blocks:", blocks, 100, Entry::id, this::placeBatch);
                }
                // every stack held and right-clicked once; a block item only places its block, so one per family is enough
                case "quick" -> {
                    int n = 0;
                    Set<Item> placers = new HashSet<>(representatives(true));
                    for (Entry e : stacks()) {
                        if (e.stack().getItem() instanceof BlockItem && !placers.contains(e.stack().getItem())) continue;
                        boolean reset = n++ % 20 == 0;
                        if (!bad.contains(e.id())) list.add(new Task("quick:" + e.id() + e.suffix(), e.id(), () -> quick(e.stack(), reset)));
                    }
                }
                case "entities" -> {
                    BuiltInRegistries.ENTITY_TYPE.forEach(type -> {
                        String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
                        if (!type.canSummon() || id.equals("cobblemon:pokemon")) return;
                        list.add(new Task("entities:" + id, id, () -> entity(type)));
                    });
                    for (String species : new String[] {"charmander", "pikachu", "gyarados", "magikarp", "ditto", "snorlax", "gengar", "eevee", "onix", "rayquaza", "lapras", "wailord"}) {
                        list.add(new Task("pokemon:" + species, species, () -> pokemon(species)));
                    }
                }
                case "screens" -> screens(list);
                default -> throw new IllegalArgumentException(phase);
            }
            int i = 0;
            for (Task t : list) {
                if (i++ % shards != shard) continue;
                if (only != null && !t.key.startsWith("bulk:") && !only.contains(t.id) && !only.contains(t.key)) continue;
                all.add(t);
            }
            event("COUNT", phase + "=" + list.size());
        }
        return all;
    }

    private record Entry(String id, String suffix, ItemStack stack) {}

    /** Every registry item plus every distinct component variant in the creative tabs. */
    private List<Entry> stacks() {
        List<Entry> all = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR) all.add(new Entry(BuiltInRegistries.ITEM.getKey(item).toString(), "", item.getDefaultInstance()));
        }
        Map<String, List<ItemStack>> seen = new HashMap<>();
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            if (tab.getType() != CreativeModeTab.Type.CATEGORY) continue;
            for (ItemStack stack : tab.getDisplayItems()) {
                if (stack.isEmpty() || ItemStack.isSameItemSameComponents(stack, stack.getItem().getDefaultInstance())) continue;
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                List<ItemStack> known = seen.computeIfAbsent(id, k -> new ArrayList<>());
                if (known.stream().anyMatch(o -> ItemStack.isSameItemSameComponents(o, stack))) continue;
                known.add(stack);
                all.add(new Entry(id, "#" + known.size(), stack.copy()));
            }
        }
        return all;
    }

    private List<Item> representatives(boolean blocks) {
        Map<String, Integer> families = new HashMap<>();
        List<Item> list = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR || blocks && !(item instanceof BlockItem)) continue;
            String family = BuiltInRegistries.ITEM.getKey(item).getNamespace() + "|" + item.getClass().getName()
                    + "|" + (item instanceof BlockItem b ? b.getBlock().getClass().getName() : "");
            // a named list (-Dladsqa.only) is always tested in full
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            if (only != null ? only.contains(id) || only.contains((blocks ? "blocks:" : "items:") + id)
                    : families.merge(family, 1, Integer::sum) <= 1) list.add(item);
        }
        return list;
    }

    private void batches(List<Task> list, String prefix, List<Entry> entries, int size, java.util.function.Function<Entry, String> id, Batch body) {
        List<Entry> wanted = only == null ? entries : entries.stream()
                .filter(e -> only.contains(e.id()) || only.contains(prefix + e.id())).toList();
        for (int i = 0; i < wanted.size(); i += size) {
            String name = prefix + i / size;
            List<Entry> part = wanted.subList(i, Math.min(i + size, wanted.size()));
            list.add(new Task(name, name, () -> batch(name, part, body)));
        }
    }

    private interface Batch { void run(List<Entry> part) throws Exception; }

    /** Runs a batch; one that crashed without naming its culprit is run as two halves. */
    private void batch(String name, List<Entry> part, Batch body) throws Exception {
        key = name;
        List<Entry> left = part.stream().filter(e -> !bad.contains(e.id())).toList();
        if (left.isEmpty()) return;
        if (!split.contains(name)) {
            step("batch " + left.get(0).id() + " .. " + left.get(left.size() - 1).id());
            body.run(left);
            return;
        }
        if (part.size() == 1) {
            event("BULKCULPRIT", part.get(0).id());
            return;
        }
        int half = part.size() / 2;
        for (int i = 0; i < 2; i++) {
            String child = name + "." + i;
            if (doneKeys.contains(child)) continue;
            key = child;
            reset();
            batch(child, i == 0 ? part.subList(0, half) : part.subList(half, part.size()), body);
            write(done, child);
        }
        key = name;
    }

    private void culprit(String id, Throwable t) {
        if (!bad.add(id)) return;
        write(badFile, id);
        while (t.getCause() != null) t = t.getCause();
        StringBuilder b = new StringBuilder(id).append(' ').append(t);
        StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < Math.min(8, st.length); i++) b.append(" @ ").append(st[i]);
        event("BULKCULPRIT", b.toString());
    }

    private void renderBatch(List<Entry> part) throws Exception {
        look(0, 0);
        client(() -> mc.setScreen(new BatchScreen(part)));
        frames(2);
        client(() -> mc.setScreen(null));
    }

    private void placeBatch(List<Entry> part) throws Exception {
        look(0, -18);
        server(p -> {
            ServerLevel level = p.serverLevel();
            for (int i = 0; i < part.size(); i++) {
                BlockPos pos = new BlockPos(i % 10 - 5, SPAWN_Y + i / 10, 9);
                try {
                    level.setBlock(pos, ((BlockItem) part.get(i).stack().getItem()).getBlock().defaultBlockState(), 2 | 16);
                } catch (Throwable t) {
                    culprit(part.get(i).id(), t);
                }
            }
        });
        ticks(6);
        frames(3);
        server(p -> {
            for (int i = 0; i < 100; i++) p.serverLevel().setBlock(new BlockPos(i % 10 - 5, SPAWN_Y + i / 10, 9), Blocks.AIR.defaultBlockState(), 2 | 16);
        });
        ticks(1);
    }

    private void quick(ItemStack stack, boolean clean) throws Exception {
        if (clean || on(() -> mc.screen != null || mc.level.dimension() != Level.OVERWORLD || mc.player.distanceToSqr(0.5, SPAWN_Y, 0.5) > 4 || mc.player.isPassenger())) reset();
        step("hold-use");
        Tag saved = saved(stack);
        server(p -> {
            p.getInventory().clearContent();
            p.getInventory().setItem(0, forServer(p, saved));
            p.getCooldowns().removeCooldown(stack.getItem());
            p.containerMenu.broadcastChanges();
        });
        client(() -> {
            mc.player.getInventory().selected = 0;
            mc.player.getInventory().setItem(0, stack.copy());
            mc.player.setYRot(0);
            mc.player.setXRot(35);
            mc.options.keyUse.setDown(true);
            mc.startUseItem();
        });
        ticks(1);
        client(() -> {
            mc.options.keyUse.setDown(false);
            if (mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player);
        });
        closeScreen();
    }

    private void screens(List<Task> list) {
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            String id = String.valueOf(BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab));
            if (tab.shouldDisplay()) list.add(new Task("tab:" + id, id, () -> tab(tab)));
        }
        int n = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            if (n++ % 25 != 1) continue;
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            list.add(new Task("jei:" + id, id, () -> jei(item)));
        }
        Set<String> vanilla = Set.of("key.categories.movement", "key.categories.gameplay", "key.categories.inventory",
                "key.categories.creative", "key.categories.multiplayer", "key.categories.ui", "key.categories.misc");
        for (KeyMapping m : mc.options.keyMappings) {
            if (vanilla.contains(m.getCategory())) continue;
            String name = m.getName();
            String low = name.toLowerCase();
            if (low.contains("screenshot") || low.contains("fullscreen") || low.contains("disconnect") || low.contains("quit")) continue;
            list.add(new Task("key:" + name, name, () -> pressKey(m)));
        }
        list.add(new Task("misc:f5", "misc:f5", this::perspectives));
        list.add(new Task("misc:sleep", "misc:sleep", this::sleep));
        for (ResourceKey<Level> dim : mc.getSingleplayerServer().levelKeys()) {
            if (dim == Level.OVERWORLD) continue;
            list.add(new Task("dim:" + dim.location(), dim.location().toString(), () -> dimension(dim)));
        }
    }

    private void run(Task task) throws Exception {
        key = task.key;
        long start = System.currentTimeMillis();
        boolean quick = task.key.startsWith("quick:");
        if (!quick) step("reset");
        try {
            if (!quick) reset();
            task.body.run();
        } catch (Exception e) {
            Throwable c = e;
            while (c.getCause() != null) c = c.getCause();
            StackTraceElement[] st = c.getStackTrace();
            event("STEPFAIL", c + (st.length > 0 ? " @ " + st[0] + (st.length > 1 ? " @ " + st[1] : "") : ""));
        }
        checkAlive();
        long ms = System.currentTimeMillis() - start;
        if (ms > 5000 && !key.startsWith("tab:") && !key.startsWith("dim:") && !key.equals("misc:sleep")) event("SLOW", ms + " ms");
        write(done, key);
    }

    private void camera(CameraType type) {
        client(() -> mc.options.setCameraType(type));
    }

    private void look(float yaw, float pitch) {
        client(() -> {
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
            mc.player.yRotO = yaw;
            mc.player.xRotO = pitch;
        });
    }

    private void closeScreen() throws InterruptedException {
        if (on(() -> mc.screen != null)) {
            step("screen " + on(() -> mc.screen == null ? "-" : mc.screen.getClass().getName()));
            frames(2);
            client(() -> {
                if (mc.screen != null) mc.screen.onClose();
                if (mc.screen != null) mc.setScreen(null);
            });
            ticks(1);
        }
    }

    /** Re-reads a client stack with the server's registries; a client enchantment or pattern reference cannot be synced. */
    private ItemStack forServer(ServerPlayer p, Tag saved) {
        return ItemStack.parseOptional(p.registryAccess(), (CompoundTag) saved);
    }

    private Tag saved(ItemStack stack) {
        return on(() -> stack.isEmpty() ? new CompoundTag() : stack.save(mc.level.registryAccess()));
    }

    private void give(ItemStack stack, int slot) throws InterruptedException {
        Tag saved = saved(stack);
        server(p -> {
            p.getInventory().setItem(slot, forServer(p, saved));
            p.containerMenu.broadcastChanges();
        });
        for (int i = 0; i < 10 && on(() -> mc.player.getInventory().getItem(slot).getItem() != stack.getItem()); i++) ticks(1);
    }

    private void item(ItemStack stack, boolean full) throws Exception {
        step("hold");
        give(stack, 0);
        look(0, 0);
        frames(2);
        step("third-person");
        camera(CameraType.THIRD_PERSON_FRONT);
        frames(2);
        camera(CameraType.FIRST_PERSON);

        step("tooltip");
        client(() -> {
            ItemStack held = stack.copy();
            held.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL);
            held.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.ADVANCED);
        });
        step("gui");
        client(() -> mc.setScreen(new ItemScreen(stack.copy())));
        frames(2);
        step("inventory");
        client(() -> mc.setScreen(new InventoryScreen(mc.player)));
        frames(2);
        client(() -> mc.setScreen(null));

        step("use-air");
        look(0, -25);
        ticks(1);
        use(full ? 8 : 4);
        closeScreen();
        if (!full) return;

        step("use-block");
        reset();
        give(stack, 0);
        look(0, 35);
        ticks(1);
        use(4);
        closeScreen();

        step("attack");
        reset();
        give(stack, 0);
        look(0, -10);
        ticks(1);
        client(() -> mc.startAttack());
        ticks(2);
        closeScreen();

        step("offhand");
        reset();
        give(stack, 40);
        frames(2);
        look(0, -25);
        client(() -> mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND));
        ticks(2);
        camera(CameraType.THIRD_PERSON_BACK);
        frames(2);
        closeScreen();

        step("display");
        reset();
        look(0, 15);
        server(p -> {
            ServerLevel level = p.serverLevel();
            EquipmentSlot slot = p.getEquipmentSlotForItem(stack);
            p.setItemSlot(slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND ? EquipmentSlot.HEAD : slot, stack.copy());
            p.containerMenu.broadcastChanges();
            level.setBlock(new BlockPos(1, SPAWN_Y + 1, 4), Blocks.STONE.defaultBlockState(), 2);
            ItemFrame frame = new ItemFrame(level, new BlockPos(1, SPAWN_Y + 1, 3), Direction.NORTH);
            frame.setItem(stack.copy(), false);
            level.addFreshEntity(frame);
            ItemEntity dropped = new ItemEntity(level, -0.7, SPAWN_Y + 0.5, 2.5, stack.copy(), 0, 0, 0);
            dropped.setPickUpDelay(32000);
            level.addFreshEntity(dropped);
        });
        ticks(3);
        frames(2);
        step("worn-third-person");
        camera(CameraType.THIRD_PERSON_FRONT);
        ticks(1);
        frames(2);
    }

    /** The real right-click path, held for some ticks, then released. */
    private void use(int hold) throws InterruptedException {
        client(() -> {
            mc.options.keyUse.setDown(true);
            mc.startUseItem();
        });
        ticks(hold);
        client(() -> mc.options.keyUse.setDown(false));
        ticks(2);
    }

    private void block(BlockItem item) throws Exception {
        step("place");
        give(item.getDefaultInstance(), 0);
        look(0, 35);
        ticks(1);
        client(() -> mc.startUseItem());
        ticks(2);
        closeScreen();
        server(p -> {
            ServerLevel level = p.serverLevel();
            if (level.getBlockState(target).isAir()) level.setBlock(target, item.getBlock().defaultBlockState(), 3);
        });
        step("render");
        ticks(10);
        frames(2);
        step("right-click");
        server(p -> {
            p.getInventory().clearContent();
            p.containerMenu.broadcastChanges();
        });
        ticks(1);
        client(() -> mc.startUseItem());
        ticks(2);
        closeScreen();
        step("break");
        client(() -> mc.gameMode.startDestroyBlock(target, Direction.UP));
        ticks(2);
        server(p -> p.serverLevel().destroyBlock(target, true, p));
        ticks(3);
        frames(1);
    }

    private void entity(net.minecraft.world.entity.EntityType<?> type) throws Exception {
        step("summon");
        look(0, 10);
        int[] id = {-1};
        server(p -> {
            ServerLevel level = p.serverLevel();
            Entity e = type.create(level);
            if (e == null) return;
            e.moveTo(0.5, SPAWN_Y, 3.5, 180f, 0f);
            if (e instanceof Mob mob) mob.finalizeSpawn(level, level.getCurrentDifficultyAt(target), MobSpawnType.COMMAND, null);
            level.addFreshEntityWithPassengers(e);
            id[0] = e.getId();
        });
        if (id[0] < 0) {
            event("STEPFAIL", "type.create returned null");
            return;
        }
        step("render");
        ticks(20);
        frames(2);
        interact(id[0]);
    }

    private void interact(int id) throws Exception {
        step("interact");
        client(() -> {
            Entity e = mc.level.getEntity(id);
            if (e != null) mc.gameMode.interact(mc.player, e, InteractionHand.MAIN_HAND);
        });
        ticks(4);
        frames(1);
        closeScreen();
        step("hit");
        client(() -> {
            Entity e = mc.level.getEntity(id);
            if (e != null && e.isAttackable()) mc.gameMode.attack(mc.player, e);
        });
        ticks(5);
        frames(1);
        closeScreen();
    }

    private void pokemon(String species) throws Exception {
        step("summon");
        look(0, 10);
        command("execute positioned 0.5 " + SPAWN_Y + " 3.5 run pokespawn " + species);
        step("render");
        ticks(30);
        frames(3);
        Integer id = on(() -> {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals("cobblemon:pokemon")) return e.getId();
            }
            return null;
        });
        if (id == null) event("STEPFAIL", "no pokemon entity appeared");
        else interact(id);
    }

    private void tab(CreativeModeTab tab) throws Exception {
        step("open");
        client(() -> {
            CreativeModeInventoryScreen s = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), true);
            mc.setScreen(s);
            s.selectTab(tab);
        });
        frames(3);
        int rows = on(() -> Math.max(0, (tab.getDisplayItems().size() + 8) / 9 - 5));
        for (int row = 0; row < rows; row++) {
            step("scroll " + row);
            client(() -> {
                if (mc.screen != null) mc.screen.mouseScrolled(0, 0, 0, -1.0);
            });
            frames(1);
        }
        event("TAB", "rows=" + rows + " items=" + on(() -> tab.getDisplayItems().size()));
        client(() -> mc.setScreen(null));
    }

    private void jei(Item item) throws Exception {
        if (!JeiHook.ready()) {
            event("STEPFAIL", "JEI runtime not available");
            return;
        }
        for (boolean usages : new boolean[] {false, true}) {
            step(usages ? "usages" : "recipes");
            client(() -> JeiHook.show(item.getDefaultInstance(), usages));
            ticks(1);
            frames(3);
            closeScreen();
        }
    }

    private void pressKey(KeyMapping m) throws Exception {
        InputConstants.Key bound = m.key;
        boolean keyboard = !m.isUnbound() && bound.getType() == InputConstants.Type.KEYSYM;
        step("press " + (m.isUnbound() ? "unbound" : bound.getName()));
        give(Items.STICK.getDefaultInstance(), 0);
        client(() -> {
            if (keyboard) {
                mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), bound.getValue(), 0, 1, 0);
            } else {
                m.clickCount++;
            }
            m.setDown(true);
        });
        ticks(8);
        frames(3);
        event("KEY", (m.isUnbound() ? "unbound" : bound.getName()) + " screen=" + on(() -> mc.screen == null ? "-" : mc.screen.getClass().getName()));
        client(() -> {
            if (mc.screen != null) mc.setScreen(null);
            if (keyboard) mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), bound.getValue(), 0, 0, 0);
            m.setDown(false);
        });
        ticks(3);
        closeScreen();
        // toggles (hide HUD, freecam ...) get pressed a second time
        client(() -> {
            if (!m.isUnbound()) KeyMapping.click(bound);
            else m.clickCount++;
        });
        ticks(3);
        closeScreen();
    }

    private void perspectives() throws Exception {
        for (ItemStack held : new ItemStack[] {ItemStack.EMPTY, Items.DIAMOND_SWORD.getDefaultInstance(), Items.FILLED_MAP.getDefaultInstance(), Items.BOW.getDefaultInstance()}) {
            give(held, 0);
            for (CameraType type : CameraType.values()) {
                step(type.name());
                camera(type);
                ticks(3);
                frames(3);
            }
        }
    }

    private void sleep() throws Exception {
        step("bed");
        command("setblock 0 " + SPAWN_Y + " 2 minecraft:red_bed[facing=south,part=foot]");
        command("setblock 0 " + SPAWN_Y + " 3 minecraft:red_bed[facing=south,part=head]");
        command("time set 13000");
        try {
            look(0, 35);
            ticks(5);
            client(() -> mc.startUseItem());
            ticks(60);
            frames(5);
            event("SLEEP", "sleeping=" + on(() -> mc.player.isSleeping()));
            camera(CameraType.THIRD_PERSON_BACK);
            ticks(60);
            frames(3);
        } finally {
            command("time set 6000");
        }
    }

    private void dimension(ResourceKey<Level> dim) throws Exception {
        step("enter");
        server(p -> {
            ServerLevel level = p.server.getLevel(dim);
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.teleportTo(level, 0.5, 120, 0.5, 0f, 10f);
        });
        for (int i = 0; i < 1200 && !on(() -> mc.level != null && mc.level.dimension() == dim && mc.screen == null); i++) ticks(1);
        step("inside");
        ticks(100);
        frames(20);
        event("DIM", "client=" + on(() -> mc.level.dimension().location().toString()));
        step("back");
        reset();
        for (int i = 0; i < 1200 && !on(() -> mc.level != null && mc.level.dimension() == Level.OVERWORLD && mc.screen == null); i++) ticks(1);
        ticks(20);
    }

    /** Draws many stacks: slot, tooltip and every display context (hands, head, ground, frame). */
    private final class BatchScreen extends Screen {
        private final List<Entry> part;

        BatchScreen(List<Entry> part) {
            super(Component.literal("ladsqa batch"));
            this.part = part;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            super.render(g, mouseX, mouseY, partialTick);
            for (int i = 0; i < part.size(); i++) {
                if (bad.contains(part.get(i).id())) continue;
                ItemStack stack = part.get(i).stack().copy();
                int x = 10 + i % 10 * 20, y = 10 + i / 10 * 20;
                try {
                    stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL);
                    stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.ADVANCED);
                    g.renderItem(stack, x, y);
                    g.renderItemDecorations(font, stack, x, y);
                    g.renderTooltip(font, stack, x, y + 100);
                    for (ItemDisplayContext context : ItemDisplayContext.values()) {
                        if (context == ItemDisplayContext.NONE) continue;
                        boolean left = context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
                        g.pose().pushPose();
                        g.pose().translate(x + 8, y + 8, 150);
                        g.pose().scale(16, -16, 16);
                        mc.getItemRenderer().renderStatic(mc.player, stack, context, left, g.pose(), g.bufferSource(), mc.level, 0xF000F0, OverlayTexture.NO_OVERLAY, 0);
                        g.pose().popPose();
                    }
                    g.flush();
                } catch (Throwable t) {
                    // in a normal game this exception ends it; here it is recorded and the rest is still drawn
                    culprit(part.get(i).id(), t);
                }
            }
        }
    }

    /** Draws one stack the way a slot and its tooltip do. */
    private static final class ItemScreen extends Screen {
        private final ItemStack stack;

        ItemScreen(ItemStack stack) {
            super(Component.literal("ladsqa item"));
            this.stack = stack;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            super.render(g, mouseX, mouseY, partialTick);
            g.renderItem(stack, 20, 20);
            g.renderItemDecorations(font, stack, 20, 20);
            g.renderTooltip(font, stack, 40, 60);
        }
    }
}
