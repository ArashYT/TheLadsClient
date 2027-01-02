package com.thelads.core.perf.speed;

import com.thelads.core.config.ConfigManager;
import com.thelads.core.perf.AntimatterGuard;
import java.util.Map;
import org.slf4j.LoggerFactory;

/**
 * Every "Lads Speed" method and its switch: our own implementations of the methods of vancevoj's Antimatter, rebuilt with his
 * permission. Who decides, strongest first: the real Antimatter is installed (all off), {@code -Dlads.speed=false} (all off),
 * {@code -Dlads.speed.<id>=true|false}, the player's switches in Performance, the default. Anti-ban: a {@link #network} method
 * also needs {@link SpeedGate#allowed()}, whatever the switches say.
 *
 * <p>Loaded while mixins are being chosen: no Minecraft class may be touched from here.
 */
public enum SpeedFeature {
    UI_SNAPPY("ui.snappy", "ui", true, false, "Snappy Menus", "Skips the title fade, the hold on the loading picture and the slide of toasts."),
    UI_BOOT_FADE("ui.bootFade", "ui", true, false, "Short Startup Fade", "Fades from the loading screen into the title screen in half a second."),
    UI_INSTANT_KEYS("ui.instantKeys", "ui", true, true, "Instant Screen Keys", "Opens the inventory, chat and other screens on the next frame instead of the next tick."),
    UI_SHOT_WORK("ui.shotWork", "ui", true, false, "Smooth Screenshots", "Copies a screenshot from the graphics card alongside the frames, so taking one does not freeze the game."),
    UI_PREWARM("ui.prewarm", "ui", true, true, "Creative Menu Prep", "Builds the creative tabs and item search while the world loads, so the first opening is not slow."),
    UI_JOIN_PREFETCH("ui.joinPrefetch", "ui", true, false, "Join Prep", "Loads the code a world needs while you are still on the title screen."),

    JOIN_FAST_EXIT("join.fastExit", "join", true, true, "Early World View", "Closes the loading screen on the first frame after the chunk you stand in is ready."),
    JOIN_FIRST_VIEW("join.firstView", "join", true, true, "No Terrain Fade", "New terrain appears at once instead of fading in."),
    JOIN_QUICK_LOGIN("join.quickLogin", "join", true, false, "Quick Login", "Handles the steps of joining your own world without waiting for the next tick."),
    JOIN_ADVANCEMENTS("join.advancements", "join", true, false, "Fast Advancements", "Puts large advancement lists together in one pass."),
    JOIN_STRONGHOLD_RINGS("join.strongholdRings", "join", true, false, "Stronghold Search", "Works out stronghold places on its own small thread pool, away from world loading."),
    JOIN_KEY_PAIR("join.keyPair", "join", true, false, "Early Key Pair", "Makes the encryption keys of a singleplayer world before they are needed."),
    JOIN_BIOME_TREE("join.biomeTree", "join", true, false, "Fast Biome Tree", "Builds the biome lookup with each middle point computed once."),
    JOIN_TEMPLATE_CACHE("join.templateCache", "join", true, false, "Structure Disk Cache", "Keeps old structures on disk once they were updated to this game version."),

    QUIT_GUARD("quit.guard", "quit", true, false, "Stuck Close Guard", "Ends the game if closing hangs, only after every world is saved."),
    QUIT_UNLOAD("quit.unload", "quit", true, false, "Gentle World Unload", "Gives other threads room while the last chunks of a closing world are written."),
    QUIT_LEFT_WORLD("quit.leftWorld", "quit", true, false, "Free the Left World", "Lets go of the world you left once you are back on the title screen."),

    MEM_IDS("mem.ids", "mema", true, false, "Shared Names", "Keeps one copy of texts that many game ids repeat."),
    MEM_SHAPES("mem.shapes", "mema", true, false, "Shared Shapes", "Block shapes that are the same use the same lists and grids."),
    MEM_STATES("mem.states", "mema", true, false, "Compact Block States", "Finds neighbouring block states by calculation instead of a table for each one."),
    MEM_MODELS("mem.models", "mema", true, false, "Shared Model Quads", "Models with the same faces use the same data."),
    MEM_LAZY_MODELS("mem.lazyModels", "mema", false, false, "Models on First Use", "Prepares a block model when it is first drawn instead of at startup. Can cause a small hitch the first time."),
    BOOT_RESOLVE_ONCE("boot.resolveOnce", "mema", true, false, "Resolve Models Once", "Looks up each model's parents and textures once."),

    MEM_FIXERS("mem.fixers", "memb", true, false, "Converters on Use", "Builds the converters for old worlds only when old data has to be read."),
    MEM_CONTAINER_LOCKS("mem.containerLocks", "memb", true, false, "Small Chunk Locks", "Replaces several lock objects in every chunk section with one number."),
    MEM_ENTITY_MODELS("mem.entityModels", "memb", true, false, "Shared Mob Models", "Mob models that are the same share their boxes."),
    MEM_GLYPHS("mem.glyphs", "memb", true, false, "Packed Letters", "Keeps the pixels of rarely used letters packed."),
    MEM_WAITING_TICKS("mem.waitingTicks", "memb", true, false, "Single Tick List", "Holds the waiting block updates of a chunk once instead of twice."),
    MEM_TEMPLATES("mem.templates", "memb", true, false, "Shared Positions", "Structures share the block positions they have in common."),
    MEM_PROBE("mem.probe", "memb", true, false, "Memory Counters", "Counts what the memory methods save, for the log."),

    BOOT_FONT_PREP("boot.fontPrep", "boot", true, false, "Early Font Loading", "Prepares the fonts in the background before they are needed."),
    BOOT_STITCH_FAST("boot.stitchFast", "boot", true, false, "Quick Texture Packing", "Skips places already known to be full while the big texture sheets are packed."),
    BOOT_SHAPE_MEMO("boot.shapeMemo", "boot", true, false, "Shape Answers Kept", "Remembers which block faces can hold things up."),
    BOOT_GRID_UNION("boot.gridUnion", "boot", true, false, "Fast Shape Joining", "Joins block shapes a row at a time."),
    BOOT_SHAPE_ONCE("boot.shapeOnce", "boot", true, false, "Check Shapes Once", "Uses a shape check again for block states with the same shape."),
    BOOT_SHADER_CACHE("boot.shaderCache", "boot", true, false, "Shader Disk Cache", "Keeps compiled shaders on disk for the next start."),
    GC_G1_ROOM("gc.g1Room", "boot", false, false, "More Free Memory", "Asks the memory cleaner to keep more room free. Uses more memory."),

    PACING_EXACT_CLOCK("pacing.exactClock", "pacing", true, false, "Exact Motion Clock", "Places moving things with a finer clock, so motion between ticks is even."),
    PACING_GOVERNOR("pacing.governor", "pacing", true, false, "Frame Budget", "Spreads extra work over the frames that have time left."),
    PACING_THREAD_HYGIENE("pacing.threadHygiene", "pacing", true, false, "Background Priority", "Background threads give way to the threads that draw and run the game."),
    PACING_LIMIT_WORKERS("pacing.limitWorkers", "pacing", false, false, "Fewer Workers", "Uses fewer background threads while you are in a world."),
    PACING_SOUND_LISTENER("pacing.soundListener", "pacing", true, false, "Smooth Sound Position", "Tells the sound thread where you are at a steady rate instead of on every frame."),
    PACING_TICK_SPREAD("pacing.tickSpread", "pacing", true, false, "Spread Tick Work", "Updates moving textures one frame after the tick, so the tick frame is shorter."),
    PACING_MOUSE_RESAMPLE("pacing.mouseResample", "pacing", true, true, "Even Mouse Motion", "Lines mouse movement up with the time of each frame."),
    PACING_MOUSE_LATE("pacing.mouseLate", "pacing", true, true, "Late Mouse Read", "Reads the mouse once more right before the view is drawn."),

    SIM_CHUNK_ACCESS("sim.chunkAccess", "sima", true, false, "Last Chunk Kept", "A world remembers the chunk it read last, so the next block read there is quicker."),
    SIM_BRAIN("sim.brain", "sima", true, false, "Flat Mob Brains", "Villagers and other thinking mobs go through their tasks as plain lists."),
    SIM_POI("sim.poi", "sima", true, false, "Focused Bed Search", "Villagers and portals search only the heights of a chunk that hold beds, job sites or portals."),
    SIM_ENTITY_QUERY("sim.entityQuery", "sima", true, false, "Direct Entity Search", "Searches for the entities in a box without making helper objects."),
    SIM_SECTION_INDEX("sim.sectionIndex", "sima", true, false, "Sorted Entity Sections", "Keeps sorted lists of the entity sections that are searched again and again."),

    SIM_BE_DISPATCH("sim.beDispatch", "simb", true, false, "Chest and Furnace Ticks", "Asks once for a chunk, not once for every chest and furnace in it, whether it runs."),
    SIM_CHUNK_TICK("sim.chunkTick", "simb", true, false, "Random Tick Picks", "Picks the spots for random ticks, like crop growth, without making an object for each one."),
    SIM_SECTION_MASK("sim.sectionMask", "simb", true, false, "Block Reach Map", "Knows where blocks reach out of their cell or react to touch, and skips the rest."),
    SIM_COLLIDE("sim.collide", "simb", true, false, "Fast Full-Block Collisions", "Works out collisions with full blocks by plain arithmetic."),
    SIM_FLUID_SPREAD("sim.fluidSpread", "simb", true, false, "Lean Water Flow", "Water and lava first check where they can flow, then work out the rest."),
    SIM_RECIPES("sim.recipes", "simb", true, false, "Recipe Shortlist", "Crafting and furnaces test only the recipes their items can make."),

    TICK_BLOCK_EFFECTS("tick.blockEffects", "tick", true, false, "Fewer Effect Checks", "Asks only the blocks around you that can show an effect, like torches and leaves."),
    TICK_BIOMES("tick.biomes", "tick", true, false, "Biome Blend Kept", "Works out the sky, fog and music biomes again only when you moved or a chunk arrived."),
    TICK_IDLE_BLOCKS("tick.idleBlocks", "tick", true, false, "Resting Chests", "Skips closed chests, still bells and shulker boxes, whose tick only moves a lid."),

    LIGHT_ENGINE_BLOCK("light.engineBlock", "light", true, false, "Fast Block Light", "Works out torch light with the game's own rules on a table of the touched chunks. Same light."),
    LIGHT_ENGINE_SKY("light.engineSky", "light", true, false, "Fast Sky Light", "Works out sky light the same way. Same light."),
    LIGHT_ENGINE_REMESH("light.engineRemesh", "light", true, false, "Fewer Light Rebuilds", "Rebuilds only the chunk parts whose light really changed."),
    LIGHT_SNAPSHOTS("light.snapshots", "light", true, false, "Light Maps without Copies", "Publishes new light without copying the whole light map."),
    LIGHT_PACKET_MARKS("light.packetMarks", "light", true, false, "Single Light Marks", "Marks each chunk part once for every light update from the server."),

    WORLDGEN_DENSITY("worldgen.density", "wga", true, false, "Terrain Noise in Boxes", "Works out the noise of new terrain a box at a time, with the per-height work done once."),
    WORLDGEN_SURFACE("worldgen.surface", "wga", true, false, "Surface in Stretches", "Chooses the block once for a stretch of a column instead of once per block."),
    WORLDGEN_BIOMES("worldgen.biomes", "wga", true, false, "Biome Columns", "Searches the biome once per column above the ground."),
    WORLDGEN_AQUIFER("worldgen.aquifer", "wga", true, false, "Water Pocket Lookup", "Looks up nearby underground water once per grid cell instead of once per block."),

    WORLDGEN_REGION("worldgen.region", "wgb", true, false, "Direct Neighbour Chunks", "New chunks reach their neighbours without a check for every block."),
    WORLDGEN_FEATURES("worldgen.parallelFeatures", "wgb", true, false, "Trees and Ores Together", "Places trees, ores and structure parts of several new chunks at once where they cannot touch."),
    WORLDGEN_MORE("worldgen.moreAtOnce", "wgb", true, false, "More Chunks at Once", "Loads up to 16 new chunks at once instead of 4, nearest first."),

    CHUNKS_PALETTE_READS("chunks.paletteReads", "chunks", true, false, "Direct Block Reads", "Reads blocks straight from a chunk's storage, with a fast path for the common layouts."),
    CHUNKS_CLIENT_INDEX("chunks.clientIndex", "chunks", true, false, "Quick Chunk Slots", "Finds a chunk's slot with one multiplication."),
    CHUNKS_PACK_FAST("chunks.packFast", "chunks", true, false, "Fast Chunk Saving", "Packs a chunk for saving through one small table instead of new ones per part."),

    RENDER_MODEL_FAST("render.modelFast", "enta", true, false, "Fast Mob Models", "Works out each corner of a model part once instead of three times."),
    RENDER_QUAD_FAST("render.quadFast", "enta", true, false, "Direct Model Faces", "Writes finished model faces straight into the draw buffer."),
    RENDER_ITEM_LISTS("render.itemLists", "enta", true, false, "Items in One Piece", "Writes an item's colour and light once for the whole item instead of once per face."),
    RENDER_MOVING_BLOCKS("render.movingBlocks", "enta", true, false, "Kept Moving Blocks", "Blocks moved by pistons and falling blocks keep their finished faces while the light stays the same."),

    RENDER_ENTITY_CULL("render.entityCull", "entb", true, false, "Hidden Mobs Skipped", "Does not draw mobs and chests that are fully hidden behind solid terrain."),
    RENDER_CROWD("render.crowd", "entb", true, false, "Mobs on Several Cores", "Prepares mobs, items and chests for drawing on several processor cores."),

    GUI_ATLAS("gui.atlas", "gui", true, false, "Items in One Pass", "Draws the items of the hotbar and of menus together and keeps the ones that did not change."),
    GUI_SPRITE_BATCH("gui.spriteBatch", "gui", true, false, "Kept HUD Icons", "Reuses HUD icons and backgrounds that did not move."),
    GUI_VIGNETTE_SKIP("gui.vignetteSkip", "gui", true, false, "No Empty Vignette", "Leaves out the dark screen edge while it is fully invisible."),
    RENDER_MAP_ATLAS("render.mapAtlas", "gui", true, false, "Shared Map Textures", "Keeps maps in shared textures, so a wall of maps is drawn together."),

    TEXT_LAYOUT("text.layout", "text", true, false, "Kept Text", "Keeps the layout of text that did not change, on screen and in the world."),

    RENDER_PARTICLE_FAST("render.particleFast", "part", true, false, "Fast Particles", "Writes each particle as one block of four corners."),
    PARTICLES_COLLIDE("particles.collide", "part", true, false, "Lean Particle Collisions", "Particles test the same blocks without making helper objects."),
    PARTICLES_LIGHT("particles.light", "part", true, false, "Shared Particle Light", "Particles in the same block share one light lookup."),

    GL_LEAN("gl.lean", "gpua", true, false, "Lean OpenGL", "Tells the graphics driver only what changed since the last draw."),
    GPU_CLEAN_MASK("gpu.cleanMask", "gpua", true, false, "Boat Mask on Demand", "Clears the picture that keeps water out of boats only after a boat was drawn."),
    RENDER_SORT_RADIX("render.sortRadix", "gpua", true, false, "Fast See-through Sorting", "Sorts large see-through buffers in one linear pass, in the same order."),

    GPU_STOPS("gpu.stops", "gpub", true, false, "Fewer Vulkan Stops", "Vulkan: waits for the graphics card only before a command that needs it."),
    GPU_NO_MARKERS("gpu.noMarkers", "gpub", true, false, "No Vulkan Markers", "Vulkan: leaves out progress notes that only a driver crash report reads."),
    GPU_SPARE_IMAGES("gpu.spareImages", "gpub", true, false, "Spare Vulkan Images", "Vulkan without VSync: two more pictures to draw into, so the game waits less for the screen."),

    RENDER_CLOUDS("render.clouds", "frame", true, false, "Clouds Ahead of Time", "Prepares the next cloud list on another processor core."),
    FRAME_LESS_GARBAGE("frame.lessGarbage", "frame", true, false, "Less Repeated Work", "Work the game repeats for the same answer in one frame is done once."),
    SOUND_LISTENER("sound.listener", "frame", true, false, "Calm Sound Updates", "Tells the sound system where the camera is 125 times a second, not in every frame."),
    FRAME_TICK_SPREAD("frame.tickSpread", "frame", true, false, "Spread Texture Work", "Moving textures get their next picture in the frame after a game tick."),
    RENDER_WEATHER_CACHE("render.weatherCache", "frame", true, false, "Weather Once per Tick", "Reads the weather around you once per game tick and skips rain outside the picture.");

    /** Group names in page order, each with the heading it gets in Performance; a group is also a mixin config and a package. */
    static final Map<String, String> GROUPS = orderedGroups();

    public final String id, group, title, description;
    public final boolean defaultOn;
    /** Changes what or when the client sends: runs only where {@link SpeedGate} allows it. */
    public final boolean network;

    private volatile boolean on, user, failed;
    private boolean atStart;

    private static volatile boolean antimatter, master = true;

    static {
        antimatter = AntimatterGuard.modPresent();
        Map<String, Boolean> saved = ConfigManager.savedPerformanceSwitches();
        master = saved.getOrDefault(Speed.OPTION, true);
        for (SpeedFeature f : values()) {
            f.user = saved.getOrDefault(f.title, f.defaultOn);
            f.refresh();
            f.atStart = f.on;
        }
    }

    SpeedFeature(String id, String group, boolean defaultOn, boolean network, String title, String description) {
        this.id = id;
        this.group = group;
        this.defaultOn = defaultOn;
        this.network = network;
        this.title = title;
        this.description = description;
    }

    /** Whether to run now; cheap enough for hot paths. Includes the server-safety gate of a {@link #network} method. */
    public boolean on() {
        return on && (!network || SpeedGate.allowed());
    }

    /**
     * The switch as the game started, never changing afterwards: whether this method's mixins apply, and what a method that
     * changes how data is laid out must ask (switching it mid-session would mix both layouts). Leaves the server gate out.
     */
    public boolean atStart() { return atStart; }

    /** Turns {@code feature} off for the rest of the session and logs why, once. The caller then does what vanilla does. */
    public static void fail(SpeedFeature feature, Throwable cause) {
        synchronized (feature) {
            if (feature.failed) return;
            feature.failed = true;
            feature.on = false;
        }
        LoggerFactory.getLogger("TheLadsCore").warn("Lads speed: {} off for this session: {}", feature.id, String.valueOf(cause), cause);
    }

    public static SpeedFeature byId(String id) {
        for (SpeedFeature f : values()) if (f.id.equals(id)) return f;
        return null;
    }

    /** Tests only. */
    void clearFailure() {
        failed = false;
        refresh();
    }

    void setUser(boolean value) {
        user = value;
        refresh();
    }

    static void setMaster(boolean value) {
        master = value;
        refreshAll();
    }

    static boolean antimatter() { return antimatter; }

    /** Tests only. */
    static void setAntimatter(boolean present) {
        antimatter = present;
        refreshAll();
    }

    /** Reads the JVM switches again. */
    static void refreshAll() {
        for (SpeedFeature f : values()) f.refresh();
    }

    private synchronized void refresh() {
        on = !failed && decide(antimatter, System.getProperty(Speed.PROPERTY), System.getProperty(Speed.PROPERTY + "." + id), master, user);
    }

    static boolean decide(boolean antimatter, String all, String own, boolean master, boolean user) {
        if (antimatter || switchedOff(all)) return false;
        if (own != null) return !switchedOff(own);
        return master && user;
    }

    private static boolean switchedOff(String value) {
        if (value == null) return false;
        String v = value.trim();
        return v.equalsIgnoreCase("false") || v.equals("0") || v.equalsIgnoreCase("off") || v.equalsIgnoreCase("no");
    }

    private static Map<String, String> orderedGroups() {
        Map<String, String> groups = new java.util.LinkedHashMap<>();
        groups.put("ui", "Menus");
        groups.put("join", "Joining a world");
        groups.put("quit", "Leaving and closing");
        groups.put("mema", "Memory: blocks and models");
        groups.put("memb", "Memory: worlds and mobs");
        groups.put("boot", "Startup");
        groups.put("pacing", "Frames and input");
        groups.put("sima", "World: mobs and entities");
        groups.put("simb", "World: blocks and chunks");
        groups.put("tick", "Client tick");
        groups.put("light", "Light");
        groups.put("wga", "New terrain: shape");
        groups.put("wgb", "New terrain: loading");
        groups.put("chunks", "Chunks");
        groups.put("enta", "Drawing: models and items");
        groups.put("entb", "Drawing: mobs");
        groups.put("gui", "Drawing: HUD and menus");
        groups.put("text", "Text");
        groups.put("part", "Particles");
        groups.put("gpua", "Graphics card: OpenGL");
        groups.put("gpub", "Graphics card: Vulkan");
        groups.put("frame", "Every frame");
        return java.util.Collections.unmodifiableMap(groups);
    }
}
