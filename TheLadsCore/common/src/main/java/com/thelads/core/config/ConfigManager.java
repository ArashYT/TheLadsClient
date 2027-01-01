package com.thelads.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.thelads.core.client.gui.ModuleGroups;
import com.thelads.core.modules.BetterResolutionModule;
import com.thelads.core.modules.HudModule;
import com.thelads.core.modules.ToggleSprintModule;
import com.thelads.core.client.util.ClientPaths;
import com.thelads.core.perf.speed.Speed;

import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.HashSet;
import java.util.Set;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;

public class ConfigManager {
    public static final String PRESET_197_FLAG = "lads197PresetApplied";
    public static final String HUD_1910_FLAG = "hud1910OverrideApplied";
    /** Without it a saved "Async on" is the old default, not a choice: parallel entity ticking is opt-in. */
    public static final String ASYNC_OPT_IN_FLAG = "asyncOptIn";
    /** Marks the 1.9.11 one-time Better F3 override (apply1911BetterF3Override). */
    public static final String F3_1911_FLAG = "betterF31911Applied";
    /** Marks the 1.9.12 one-time Keystrokes Clean look override (apply1912KeystrokesOverride). */
    private static final String MENU_FOLDS = "menuFolds", MENU_LAYOUT = "menuLayout";
    public static final String KEYSTROKES_1912_FLAG = "keystrokesStyleMigrated";
    /** Marks the 1.9.14 one-time Keystrokes Clean follow global override (apply1914KeystrokesOverride). */
    public static final String KEYSTROKES_1914_FLAG = "keystrokesCleanGlobalMigrated";
    /** Marks the 1.9.14 one-time Cloud Height override (apply1914CloudHeightOverride). */
    public static final String CLOUD_HEIGHT_1914_FLAG = "cloudHeight1914Applied";
    /** Marks the 1.9.14 one-time mob kill banner default (apply1914MobKillBannerOverride). */
    public static final String MOB_KILL_BANNER_1914_FLAG = "mobKillBanner1914Applied";
    /** 1.9.11: the game versions whose Emotes key clash (another mod's default on B) was resolved once (EmoteKeys, each version). */
    static final String EMOTE_KEYS_FLAG = "emoteKeyClashResolved";
    private static final java.util.Set<String> emoteKeysResolved = new java.util.concurrent.CopyOnWriteArraySet<>();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static File testConfigFile = null;
    private static final java.util.Map<String, JsonObject> unmanagedModules = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicLong sequence = new java.util.concurrent.atomic.AtomicLong();
    private static final Object LATER = new Object();
    private static String latestJson;
    private static File latestTargetFile;
    private static long latestOrder, writtenOrder;
    private static ScheduledExecutorService writer;

    public static void setTestConfigFile(File file) {
        synchronized (LATER) {
            testConfigFile = file;
            latestJson = null;
            latestTargetFile = null;
        }
        unmanagedModules.clear();
    }

    private static File getConfigFile() {
        if (testConfigFile != null) {
            return testConfigFile;
        }
        return ClientPaths.getConfigFile();
    }

    /** Serialize the current module + HUD state to a JSON snapshot (also used by profiles). */
    public static JsonObject toJson() {
        PackProfile.enforceHud();
        JsonObject json = new JsonObject();
        JsonObject modulesJson = new JsonObject();
        for (java.util.Map.Entry<String, JsonObject> entry : unmanagedModules.entrySet()) {
            modulesJson.add(entry.getKey(), entry.getValue().deepCopy());
        }
        for (Module module : ModuleManager.getInstance().getModules()) {
            JsonObject moduleJson = new JsonObject();
            moduleJson.addProperty("enabled", module.isEnabledSetting()); // not isEnabled: a server block must not be saved as off
            if (module instanceof HudModule) {
                HudModule hm = (HudModule) module;
                moduleJson.addProperty("useGlobalColor", hm.isUseGlobalColor());
                moduleJson.addProperty("customColor", hm.getCustomColor());
            }
            if (!module.getOptions().isEmpty()) {
                JsonObject opts = new JsonObject();
                for (Option o : module.getOptions()) {
                    opts.add(o.getName(), o.save());
                }
                moduleJson.add("options", opts);
            }
            moduleJson.addProperty("favorite", module.isFavorite());
            moduleJson.addProperty("lastModified", module.getLastModified());
            moduleJson.addProperty("lastOpened", module.getLastOpenedTime());
            modulesJson.add(module.getName(), moduleJson);
        }
        json.add("modules", modulesJson);

        JsonObject hud = new JsonObject();
        hud.addProperty("globalColor", HudSettings.getInstance().getGlobalColor());
        hud.addProperty("globalBackground", HudSettings.getInstance().getGlobalBackground());
        hud.addProperty("textShadow", HudSettings.getInstance().isTextShadowOwn()); // Own: never a server's value for the session
        hud.addProperty("softShadow", HudSettings.getInstance().isSoftShadowOwn());
        hud.addProperty("shadowOnDefault", true); // marks the 1.9.1 migration of the old Soft default (applyJson)
        hud.addProperty("hudFpsCapOnDefault", true); // marks the 1.9.2 migration of the old uncapped default (applyJson)
        hud.addProperty(HUD_1910_FLAG, true); // marks the 1.9.10 one-time HUD override (apply1910HudOverride)
        hud.addProperty(F3_1911_FLAG, true); // marks the 1.9.11 one-time Better F3 override (apply1911BetterF3Override)
        hud.addProperty(KEYSTROKES_1912_FLAG, true); // marks the 1.9.12 one-time Keystrokes Clean look override (apply1912KeystrokesOverride)
        hud.addProperty(KEYSTROKES_1914_FLAG, true); // marks the 1.9.14 one-time Keystrokes Clean follow global override (apply1914KeystrokesOverride)
        hud.addProperty(CLOUD_HEIGHT_1914_FLAG, true); // marks the 1.9.14 one-time Cloud Height override (apply1914CloudHeightOverride)
        hud.addProperty(MOB_KILL_BANNER_1914_FLAG, true); // marks the 1.9.14 one-time mob kill banner default (apply1914MobKillBannerOverride)
        hud.addProperty("backgrounds", HudSettings.getInstance().isBackgroundsOwn());
        hud.addProperty("hudFpsCapOptIn", HudSettings.getInstance().isHudFpsCapEnabled());
        hud.addProperty("hudFpsCapEnabled", HudSettings.getInstance().isHudFpsCapEnabled()); // read by 1.4.4 and older
        hud.addProperty("hudFpsLimit", HudSettings.getInstance().getHudFpsLimit());
        JsonArray favorites = new JsonArray();
        HudSettings.getInstance().getFavoriteColors().forEach(favorites::add);
        hud.add("favoriteColors", favorites);
        JsonObject positions = new JsonObject();
        for (Map.Entry<String, int[]> e : HudSettings.getInstance().getPositions().entrySet()) {
            JsonArray xy = new JsonArray();
            xy.add(e.getValue()[0]);
            xy.add(e.getValue()[1]);
            positions.add(e.getKey(), xy);
        }
        hud.add("positions", positions);
        // Anchors (1.9.0): {"to": "#hotbar" or a HUD, "at": [x, y], "x": [ref, pin, offset, room], "y": [...]}; older builds read positions only.
        JsonObject anchors = new JsonObject();
        for (Map.Entry<String, HudSettings.Anchor> e : HudSettings.getInstance().getAnchors().entrySet()) {
            HudSettings.Anchor a = e.getValue();
            JsonObject anchor = new JsonObject();
            if (a.to() != null) anchor.addProperty("to", a.to());
            anchor.add("at", ints(a.x(), a.y()));
            anchor.add("x", ints(a.h().ref(), a.h().pin(), a.h().off(), a.h().room()));
            anchor.add("y", ints(a.v().ref(), a.v().pin(), a.v().off(), a.v().room()));
            anchors.add(e.getKey(), anchor);
        }
        hud.add("anchors", anchors);
        hud.addProperty("hudScale", HudSettings.getInstance().getHudScaleOwn());
        JsonArray fade = new JsonArray();
        for (int c : HudSettings.getInstance().getFadePlaylist()) {
            fade.add(c);
        }
        hud.add("fadePlaylist", fade);

        JsonArray lockedArr = new JsonArray();
        for (String n : HudSettings.getInstance().getLocked()) lockedArr.add(n);
        hud.add("locked", lockedArr);

        JsonArray groupsArr = new JsonArray();
        for (Set<String> g : HudSettings.getInstance().getGroups()) {
            JsonArray ga = new JsonArray();
            for (String n : g) ga.add(n);
            groupsArr.add(ga);
        }
        hud.add("groups", groupsArr);

        JsonArray excMods = new JsonArray();
        for (String m : HudSettings.getInstance().getExcludedModules()) excMods.add(m);
        hud.add("excludedModules", excMods);

        JsonArray excExt = new JsonArray();
        for (String m : HudSettings.getInstance().getExcludedExternalMods()) excExt.add(m);
        hud.add("excludedExternalMods", excExt);

        json.add("hud", hud);
        JsonArray folds = new JsonArray();
        ModuleGroups.flipped().stream().sorted().forEach(folds::add);
        json.add(MENU_FOLDS, folds);
        json.addProperty(MENU_LAYOUT, com.thelads.core.client.gui.MenuLayout.current().key());
        json.addProperty(SkinLayersLodMigration.FLAG, true); // marks the 1.9.2 migration of 3D Skin Layers LOD 14 -> 8
        json.addProperty(ASYNC_OPT_IN_FLAG, true);
        json.addProperty(PRESET_197_FLAG, true); // marks the 1.9.7 one-time preset override
        JsonArray emoteKeys = new JsonArray();
        emoteKeysResolved.forEach(emoteKeys::add);
        json.add(EMOTE_KEYS_FLAG, emoteKeys);
        return json;
    }

    /**
     * Profiles and share codes restore what they saved: the one-time overrides below (apply1910HudOverride...) ran on the live config
     * already, so an older snapshot must not run them again over its own values.
     */
    static void markOverridesApplied(JsonObject hud) {
        for (String flag : new String[] {HUD_1910_FLAG, F3_1911_FLAG, KEYSTROKES_1912_FLAG, KEYSTROKES_1914_FLAG, CLOUD_HEIGHT_1914_FLAG, MOB_KILL_BANNER_1914_FLAG}) {
            hud.addProperty(flag, true);
        }
    }

    /** Most HUD positions or anchors a config, profile or share code adds: there are about 60 HUDs, a shared code could carry thousands. */
    static final int MAX_HUD_ENTRIES = 256;

    /** One HUD setting: a wrongly typed value (a hand edit, another tool) skips that setting instead of stopping the game from starting. */
    private static void hudValue(Runnable apply) {
        try {
            apply.run();
        } catch (RuntimeException skipped) {
            System.err.println("Skipped a HUD setting the config can't use: " + skipped);
        }
    }

    /** Apply a JSON snapshot to the live module + HUD state. */
    public static void applyJson(JsonObject json) {
        if (json == null) {
            return;
        }
        migrateToggles(json);
        if (json.get(MENU_FOLDS) instanceof JsonArray folds) {
            java.util.List<String> keys = new java.util.ArrayList<>();
            folds.forEach(key -> { if (key.isJsonPrimitive()) keys.add(key.getAsString()); });
            ModuleGroups.setFlipped(keys);
        }
        // The menu's layout is the player's own, outside the "hud" block that share codes carry; a snapshot without it keeps the current one.
        if (json.get(MENU_LAYOUT) instanceof com.google.gson.JsonPrimitive layout)
            com.thelads.core.client.gui.MenuLayout.set(com.thelads.core.client.gui.MenuLayout.parse(layout.getAsString()));
        if (json.get(EMOTE_KEYS_FLAG) instanceof JsonArray emoteKeys) emoteKeys.forEach(version -> { if (version.isJsonPrimitive()) emoteKeysResolved.add(version.getAsString()); });
        if (!bool(json.get(SkinLayersLodMigration.FLAG))) {
            SkinLayersLodMigration.migrate(null);
        }
        if (json.get("modules") instanceof JsonObject modulesJson) {
            migrateChat(modulesJson);
            migrateHeightLimit(modulesJson);
            migrateChatHeads(modulesJson);
            migrateDynamicLights(modulesJson);
            migrateDiscord(modulesJson);
            migrateDamageTilt(modulesJson);
            migrateParticleBudget(modulesJson);
            migrateAutohide(modulesJson);
            migrateHypixelMods(modulesJson);
            migrateUnfocusedCap(modulesJson);
            migrateHitIndicatorSize(modulesJson);
            migrateTitleScale(modulesJson);
            migrateHeadshotMark(modulesJson);
            java.util.Set<String> known = new java.util.HashSet<>();
            for (Module m : ModuleManager.getInstance().getModules()) {
                known.add(m.getName());
            }
            for (java.util.Map.Entry<String, JsonElement> entry : modulesJson.entrySet()) {
                if (!known.contains(entry.getKey()) && entry.getValue() instanceof JsonObject obj) {
                    unmanagedModules.put(entry.getKey(), obj.deepCopy());
                }
            }
            for (Module module : ModuleManager.getInstance().getModules()) {
                try {
                    if (module.getName().equals("Nametags") && !modulesJson.has("Nametags") && modulesJson.has("ToggleNametags"))
                        modulesJson.add("Nametags", modulesJson.get("ToggleNametags"));
                    // 1.7.0 renamed RenderScale to BetterResolution (same options): what only the old entry has carries over,
                    // e.g. its options when the launcher has already switched BetterResolution on or off.
                    if (module.getName().equals(BetterResolutionModule.NAME) && modulesJson.get("RenderScale") instanceof JsonObject old) {
                        if (!(modulesJson.get(BetterResolutionModule.NAME) instanceof JsonObject)) modulesJson.add(BetterResolutionModule.NAME, new JsonObject());
                        JsonObject renamed = modulesJson.getAsJsonObject(BetterResolutionModule.NAME);
                        for (var entry : old.entrySet()) if (!renamed.has(entry.getKey())) renamed.add(entry.getKey(), entry.getValue());
                    }
                    if (!modulesJson.has(module.getName())) {
                        continue;
                    }
                    JsonObject moduleJson = modulesJson.getAsJsonObject(module.getName());
                    if (module instanceof HudModule) {
                        HudModule hm = (HudModule) module;
                        if (moduleJson.has("useGlobalColor")) {
                            hm.setUseGlobalColor(moduleJson.get("useGlobalColor").getAsBoolean());
                        }
                        if (moduleJson.has("customColor")) {
                            hm.setCustomColor(moduleJson.get("customColor").getAsInt());
                        }
                    }
                    if (moduleJson.has("options")) {
                        JsonObject opts = moduleJson.getAsJsonObject("options");
                        for (Option o : module.getOptions()) {
                            if (opts.has(o.getName())) {
                                o.load(opts.get(o.getName()));
                            }
                        }
                    }
                    // 1.6.0 and older could not switch BetterF3 (an external mod or unavailable there), so the "enabled" they saved is
                    // only that module's old default: the native Better F3 keeps its own default until a save that has its 1.7.0 options.
                    boolean legacyBetterF3 = module.getName().equals("BetterF3")
                        && !(moduleJson.get("options") instanceof JsonObject saved && saved.has("Text Shadow"));
                    boolean oldAsyncDefault = module.getName().equals(com.thelads.core.modules.AsyncModule.NAME) && !bool(json.get(ASYNC_OPT_IN_FLAG));
                    if (moduleJson.has("enabled") && !legacyBetterF3 && !oldAsyncDefault) {
                        module.setEnabled(moduleJson.get("enabled").getAsBoolean());
                    }
                    if (moduleJson.has("favorite")) {
                        module.setFavorite(moduleJson.get("favorite").getAsBoolean());
                    }
                    if (moduleJson.has("lastModified")) {
                        module.setLastModified(moduleJson.get("lastModified").getAsLong());
                    }
                    if (moduleJson.has("lastOpened")) {
                        module.setLastOpenedTime(moduleJson.get("lastOpened").getAsLong());
                    }
                } catch (Exception ex) {
                    System.err.println("Failed to apply config for module: " + module.getName());
                    ex.printStackTrace();
                }
            }
        }
        if (json.get("hud") instanceof JsonObject hud) {
            hudValue(() -> {
                if (hud.has("globalColor")) {
                    HudSettings.getInstance().setGlobalColor(hud.get("globalColor").getAsInt());
                }
            });
            hudValue(() -> {
                if (hud.has("globalBackground")) {
                    HudSettings.getInstance().setGlobalBackground(hud.get("globalBackground").getAsInt());
                }
            });
            hudValue(() -> {
                if (hud.has("textShadow")) {
                    HudSettings.getInstance().setTextShadow(hud.get("textShadow").getAsBoolean());
                }
            });
            hudValue(() -> {
                if (hud.has("softShadow")) {
                    // 1.9.1 makes On the default shadow. Soft was the shipped default, so a Soft saved without the marker below was never
                    // a choice: it becomes On, once. Saved with the marker, Soft is the player's own pick and stays.
                    HudSettings.getInstance().setSoftShadow(hud.get("softShadow").getAsBoolean() && hud.has("shadowOnDefault"));
                }
            });
            hudValue(() -> {
                if (hud.has("hudFpsLimit")) {
                    HudSettings.getInstance().setHudFpsLimit(hud.get("hudFpsLimit").getAsInt());
                }
            });
            hudValue(() -> {
                if (hud.has("hudFpsCapOnDefault")) {
                    if (hud.has("hudFpsCapOptIn")) {
                        HudSettings.getInstance().setHudFpsCapEnabled(hud.get("hudFpsCapOptIn").getAsBoolean());
                    } else if (hud.has("hudFpsCapEnabled")) {
                        HudSettings.getInstance().setHudFpsCapEnabled(hud.get("hudFpsCapEnabled").getAsBoolean());
                    }
                } else {
                    // 1.9.2: HUD FPS cap is on by default at 60. Configs from 1.9.1 and older had hudFpsCapOptIn=false
                    // written by default; turn the cap on at 60 for configs that never changed it from the old default.
                    if (hud.has("hudFpsCapOptIn")) {
                        boolean optIn = hud.get("hudFpsCapOptIn").getAsBoolean();
                        if (optIn) {
                            HudSettings.getInstance().setHudFpsCapEnabled(true);
                        } else if (HudSettings.getInstance().getHudFpsLimit() == 60) {
                            HudSettings.getInstance().setHudFpsCapEnabled(true);
                        } else {
                            HudSettings.getInstance().setHudFpsCapEnabled(false);
                        }
                    } else if (hud.has("hudFpsCapEnabled")) {
                        // 1.4.1-1.4.4 saved their default (on, 60) in every config; uncapped was not an explicit choice.
                        if (HudSettings.getInstance().getHudFpsLimit() == 60) {
                            HudSettings.getInstance().setHudFpsCapEnabled(true);
                        } else {
                            HudSettings.getInstance().setHudFpsCapEnabled(hud.get("hudFpsCapEnabled").getAsBoolean());
                        }
                    } else {
                        HudSettings.getInstance().setHudFpsCapEnabled(true);
                        HudSettings.getInstance().setHudFpsLimit(60);
                    }
                }
            });
            hudValue(() -> {
                if (hud.has("backgrounds")) HudSettings.getInstance().setBackgrounds(hud.get("backgrounds").getAsBoolean());
            });
            hudValue(() -> {
                if (hud.has("favoriteColors")) {
                    var favorites = HudSettings.getInstance().getFavoriteColors(); favorites.clear();
                    for (var color : hud.getAsJsonArray("favoriteColors")) {
                        if (favorites.size() >= 24) break;
                        try { favorites.add(color.getAsInt()); } catch (RuntimeException ignored) {}
                    }
                }
            });
            if (hud.get("positions") instanceof JsonObject pos) {
                Map<String, int[]> positions = HudSettings.getInstance().getPositions();
                for (String key : pos.keySet()) {
                    if (positions.size() >= MAX_HUD_ENTRIES && !positions.containsKey(key)) continue;
                    try {
                        JsonArray xy = pos.getAsJsonArray(key);
                        HudSettings.getInstance().setPosition(key, xy.get(0).getAsInt(), xy.get(1).getAsInt());
                    } catch (Exception ignored) {
                    }
                }
            }
            if (hud.get("anchors") instanceof JsonObject anchors) {
                Map<String, HudSettings.Anchor> live = HudSettings.getInstance().getAnchors();
                for (String key : anchors.keySet()) {
                    if (live.size() >= MAX_HUD_ENTRIES && !live.containsKey(key)) continue;
                    try {
                        JsonObject a = anchors.getAsJsonObject(key);
                        JsonArray at = a.getAsJsonArray("at"), h = a.getAsJsonArray("x"), v = a.getAsJsonArray("y");
                        String to = a.has("to") ? a.get("to").getAsString() : null;
                        HudSettings.getInstance().setAnchor(key, new HudSettings.Anchor(at.get(0).getAsInt(), at.get(1).getAsInt(), to, axis(h), axis(v)));
                    } catch (Exception ignored) {
                    }
                }
            }
            if (!hud.has(HUD_1910_FLAG)) apply1910HudOverride();
            if (!hud.has(F3_1911_FLAG)) apply1911BetterF3Override();
            if (!hud.has(KEYSTROKES_1912_FLAG)) apply1912KeystrokesOverride();
            if (!hud.has(KEYSTROKES_1914_FLAG)) apply1914KeystrokesOverride();
            if (!hud.has(CLOUD_HEIGHT_1914_FLAG)) apply1914CloudHeightOverride();
            if (!hud.has(MOB_KILL_BANNER_1914_FLAG)) apply1914MobKillBannerOverride();
            hudValue(() -> {
                if (hud.has("hudScale")) HudSettings.getInstance().setHudScale(hud.get("hudScale").getAsInt());
            });
            hudValue(() -> {
                if (hud.has("fadePlaylist")) {
                    java.util.List<Integer> fade = new java.util.ArrayList<>();
                    for (JsonElement color : hud.getAsJsonArray("fadePlaylist")) {
                        if (fade.size() >= HudSettings.MAX_FADE) break;
                        try { fade.add(color.getAsInt()); } catch (RuntimeException ignored) {}
                    }
                    HudSettings.getInstance().setFadePlaylist(fade);
                }
            });
            if (hud.has("locked")) {
                HudSettings.getInstance().replaceLocked(readHudNames(hud.get("locked")));
            }
            if (hud.has("groups")) {
                java.util.List<Set<String>> groups = new java.util.ArrayList<>();
                if(hud.get("groups").isJsonArray())for(var group:hud.getAsJsonArray("groups")){
                    if(groups.size()>=256)break;
                    groups.add(readHudNames(group));
                }
                HudSettings.getInstance().replaceGroups(groups);
            }
            if (hud.has("excludedModules")) {
                HudSettings.getInstance().replaceExcludedModules(readHudNames(hud.get("excludedModules")));
            }
            if (hud.has("excludedExternalMods")) {
                HudSettings.getInstance().replaceExcludedExternalMods(readHudNames(hud.get("excludedExternalMods")));
            }
        }
        if (com.thelads.core.modules.OptiFine189Module.getInstance() != null) {
            com.thelads.core.modules.OptiFine189Module.getInstance().sync();
        }
        com.thelads.core.client.ladsapi.ServerPolicy.bumpEpoch();
        PackProfile.enforceHud();
    }

    /** Before 1.7.1 Discord presence was "Coming soon", so nothing saved for it was the player's choice: it starts from the new defaults. */
    public static void migrateDiscord(JsonObject modules) {
        if (modules.get("DiscordRPC") instanceof JsonObject discord && discord.get("options") instanceof JsonObject options
                && options.has("Share activity")) modules.remove("DiscordRPC");
    }

    /**
     * 1.9.10, once per config (owner): the Action Bar goes back to Minecraft's place over the hotbar, above the held item's name and
     * the armor row (HudDefaults); Potion Effects loses its plate; the Armor HUD shows as hotbar slots attached beside the offhand slot.
     */
    static void apply1910HudOverride() {
        HudSettings.getInstance().clearPosition(com.thelads.core.client.hud.ActionBar.MODULE);
        Module potion = ModuleManager.getInstance().getModule("Potion Effects"), armor = ModuleManager.getInstance().getModule("ArmorHUD");
        if (potion != null && potion.getOption("Background") instanceof ColorOption background) {
            background.setUseGlobal(false);
            background.setColor(0);
        }
        if (armor != null && armor.getOption("Style") instanceof DropdownOption style) style.setIndex(0);
        if (armor != null && armor.getOption("Attach to hotbar") instanceof BoolOption attach) attach.set(true);
    }

    /**
     * 1.9.11, once per config (owner): Better F3 takes its new defaults, the BetterF3 look (its own coloured lines, no plates, shadow,
     * a slide in and out). Whether it is on stays the player's choice.
     */
    static void apply1911BetterF3Override() {
        Module f3 = ModuleManager.getInstance().getModule("BetterF3");
        if (f3 != null) f3.getOptions().forEach(Option::reset);
    }

    /**
     * 1.9.12, once per config (owner): Keystrokes adopts the new "Clean" look as its default.
     * If the player picks Classic afterwards, that choice stays.
     */
    static void apply1912KeystrokesOverride() {
        Module keys = ModuleManager.getInstance().getModule("Keystrokes");
        if (keys != null && keys.getOption("Style") instanceof DropdownOption style) {
            style.setIndex(0);
        }
    }

    /**
     * 1.9.14: Keystrokes Clean mode follows the global colour by default (Key Text Color, Pressed Key Text Color,
     * Key Background Color, Pressed Key Background Color have useGlobal = true). Existing configs without the
     * 1.9.14 marker are upgraded once to follow global; player customizations saved with the marker are kept.
     */
    static void apply1914KeystrokesOverride() {
        Module keys = ModuleManager.getInstance().getModule("Keystrokes");
        if (keys instanceof com.thelads.core.modules.KeystrokesModule km) {
            km.keyColor.setUseGlobal(true);
            km.keyPressedColor.setUseGlobal(true);
            km.keyBackgroundColor.setUseGlobal(true);
            km.keyPressedBackgroundColor.setUseGlobal(true);
        }
    }

    /**
     * 1.9.14, once per config (owner): Cloud Height default ON and set to MAX (slider at max value).
     */
    static void apply1914CloudHeightOverride() {
        Module ch = ModuleManager.getInstance().getModule(com.thelads.core.modules.CloudHeightModule.NAME);
        if (ch instanceof com.thelads.core.modules.CloudHeightModule cloudHeight) {
            cloudHeight.setEnabled(true);
            cloudHeight.height.setValue(com.thelads.core.modules.CloudHeightModule.MAX_VALUE);
        }
    }

    /**
     * 1.9.14, once per config (owner): Mob kill banners default ON. If the module is off for a user,
     * do not force the whole module on; keep user's module state and set mobs = true.
     */
    static void apply1914MobKillBannerOverride() {
        Module kb = ModuleManager.getInstance().getModule("KillBanner");
        if (kb != null && kb.getOption("Mobs") instanceof BoolOption mobs) {
            mobs.set(true);
        }
    }

    /**
     * 1.7.2 turns OldDamageTilt on by default with Directional on; a config from before (no Directional saved) upgrades as the owner
     * chose: Directional off, so the tilt keeps leaning the fixed way; the module on unless the player ever changed it (lastModified 0
     * or missing, as in migrateDynamicLights: an "enabled" saved without a change is only the old default); Intensity, a choice before
     * (Subtle, Normal, Strong), becomes a percentage: Subtle 50, else 100. 1.9.10 renamed the module to Damage Tilt: the old entry
     * moves over unless the new one exists.
     */
    static void migrateDamageTilt(JsonObject modules) {
        JsonElement old = modules.remove(com.thelads.core.client.DamageTilt.OLD_NAME);
        if (old != null && !modules.has(com.thelads.core.client.DamageTilt.MODULE)) modules.add(com.thelads.core.client.DamageTilt.MODULE, old);
        if (!(modules.get(com.thelads.core.client.DamageTilt.MODULE) instanceof JsonObject tilt)) return;
        if (!(tilt.get("options") instanceof JsonObject)) tilt.add("options", new JsonObject());
        JsonObject options = tilt.getAsJsonObject("options");
        if (options.has("Directional")) return;
        options.addProperty("Directional", false);
        if (options.get("Intensity") != null) options.addProperty("Intensity", number(options.get("Intensity")) == 0 ? 50 : 100);
        JsonElement changed = tilt.get("lastModified");
        if (changed == null || changed.isJsonPrimitive() && changed.getAsJsonPrimitive().isNumber() && changed.getAsLong() == 0) tilt.remove("enabled");
    }

    /**
     * 1.8.5 folded ParticleBudget into Particle Core (on by default, with the old quota as its "Limit decorative particles" option,
     * off as ParticleBudget was). A player who had ParticleBudget on keeps the quota on with their own numbers; whatever Particle
     * Core already saved wins, so a config an older client re-saved with the old entry does not undo it.
     */
    public static void migrateParticleBudget(JsonObject modules) {
        if (!(modules.remove("ParticleBudget") instanceof JsonObject budget)) return;
        if (!(modules.get(com.thelads.core.client.ParticleCore.MODULE) instanceof JsonObject)) modules.add(com.thelads.core.client.ParticleCore.MODULE, new JsonObject());
        JsonObject core = modules.getAsJsonObject(com.thelads.core.client.ParticleCore.MODULE);
        if (!(core.get("options") instanceof JsonObject)) core.add("options", new JsonObject());
        JsonObject options = core.getAsJsonObject("options");
        JsonElement saved = budget.get("options");
        if (!options.has(com.thelads.core.client.ParticleCore.LIMIT)) options.addProperty(com.thelads.core.client.ParticleCore.LIMIT, bool(budget.get("enabled")));
        if (saved instanceof JsonObject old) {
            if (old.has("Particles per tick") && !options.has(com.thelads.core.client.ParticleCore.PER_TICK)) options.add(com.thelads.core.client.ParticleCore.PER_TICK, old.get("Particles per tick"));
            if (old.has("Distance") && !options.has(com.thelads.core.client.ParticleCore.DISTANCE)) options.add(com.thelads.core.client.ParticleCore.DISTANCE, old.get("Distance"));
        }
    }

    /**
     * 1.9.11 folded 1.8.9's Unfocused FPS cap into Dynamic FPS (built in there now). A cap the player changed carries its on/off and FPS
     * limit over as Dynamic FPS's on/off and Unfocused FPS, unless Dynamic FPS was changed itself (26.x shares this file).
     */
    public static void migrateUnfocusedCap(JsonObject modules) {
        if (!(modules.remove("UnfocusedFpsCap") instanceof JsonObject cap) || !changed(cap)) return;
        if (modules.get("DynamicFPS") instanceof JsonObject own && changed(own)) return;
        JsonObject dynamic = modules.get("DynamicFPS") instanceof JsonObject saved ? saved : new JsonObject();
        modules.add("DynamicFPS", dynamic);
        if (cap.has("enabled")) dynamic.add("enabled", cap.get("enabled"));
        dynamic.add("lastModified", cap.get("lastModified"));
        JsonElement limit = legacy(cap, "options", "FPS limit");
        if (limit != null) {
            if (!(dynamic.get("options") instanceof JsonObject)) dynamic.add("options", new JsonObject());
            dynamic.getAsJsonObject("options").add("Unfocused FPS", limit);
        }
    }

    /**
     * 1.10.0 renamed the hit indicator's own "Size" to "Arc Size": it shared its name with the HUD Size every HUD module has, so the
     * one "Size" saved was the arc's (written last). It moves to Arc Size, and the HUD Size goes back to its default.
     */
    /** 1.13.4: the title screen is no module, so Title Scale's slider moved to its settings. A Title Scale that was off drew at the default scale. */
    static void migrateTitleScale(JsonObject modules) {
        if (!(modules.remove("Title Scale") instanceof JsonObject old) || old.has("enabled") && !old.get("enabled").getAsBoolean()) return;
        if (!(old.get("options") instanceof JsonObject options) || !options.has("Scale")) return;
        JsonObject title = modules.get(ModuleGroups.TITLE_SCREEN) instanceof JsonObject saved ? saved : new JsonObject();
        JsonObject titleOptions = title.get("options") instanceof JsonObject saved ? saved : new JsonObject();
        titleOptions.add(com.thelads.core.modules.TitleScreenModule.LOGO_SCALE, options.get("Scale"));
        title.add("options", titleOptions);
        modules.add(ModuleGroups.TITLE_SCREEN, title);
    }
    static void migrateHitIndicatorSize(JsonObject modules) {
        if (modules.get("HitIndicator") instanceof JsonObject hit && hit.get("options") instanceof JsonObject options
                && !options.has("Arc Size") && options.has("Size")) options.add("Arc Size", options.remove("Size"));
    }

    /** A module entry the player changed (lastModified set); an "enabled" saved without a change is only the default. */
    private static boolean changed(JsonObject module) {
        JsonElement time = module.get("lastModified");
        return time != null && time.isJsonPrimitive() && time.getAsJsonPrimitive().isNumber() && time.getAsLong() != 0;
    }

    /** Kill Banner's "Kill Mark" is now "Headshot Mark": the player's on/off carries over. */
    static void migrateHeadshotMark(JsonObject modules) {
        if (modules.get("KillBanner") instanceof JsonObject banner && banner.get("options") instanceof JsonObject options
                && options.has("Kill Mark") && !options.has("Headshot Mark"))
            options.add("Headshot Mark", options.remove("Kill Mark"));
    }

    /** 1.9.2 grouped the 6 Hypixel modules into "HYPIXEL Mods": each old module's on/off becomes its switch, its options "<module>: <option>". */
    public static void migrateHypixelMods(JsonObject modules) {
        String[] oldNames = {"Auto GG", "Auto Friend", "Auto Tip", "Auto Play Again", "Auto Who", "Chat Cleanup"};
        boolean found = false;
        for (String n : oldNames) if (modules.has(n)) found = true;
        if (!found) return;

        JsonObject hypixelMods;
        if (modules.has("HYPIXEL Mods") && modules.get("HYPIXEL Mods") instanceof JsonObject hm) {
            hypixelMods = hm;
        } else {
            hypixelMods = new JsonObject();
            hypixelMods.addProperty("enabled", true);
            modules.add("HYPIXEL Mods", hypixelMods);
        }
        JsonObject options;
        if (hypixelMods.has("options") && hypixelMods.get("options") instanceof JsonObject opt) {
            options = opt;
        } else {
            options = new JsonObject();
            hypixelMods.add("options", options);
        }

        for (String oldName : oldNames) {
            JsonElement oldMod = modules.remove(oldName);
            if (oldMod instanceof JsonObject oldModObj) {
                if (oldModObj.has("enabled") && !options.has(oldName)) options.add(oldName, oldModObj.get("enabled"));
                if (oldModObj.has("options") && oldModObj.get("options") instanceof JsonObject oldOpts) {
                    for (String key : oldOpts.keySet()) {
                        String optName = oldName + ": " + key;
                        if (!options.has(optName)) options.add(optName, oldOpts.get(key));
                    }
                }
            }
        }
    }

    /** Bed Wars Height Limit became an option of HYPIXEL Mods; keeps the on/off the player had. */
    static void migrateHeightLimit(JsonObject modules) {
        JsonElement old = legacy(modules, "Bed Wars Height Limit", "enabled");
        if (old == null) return;
        if (!(modules.get("HYPIXEL Mods") instanceof JsonObject)) modules.add("HYPIXEL Mods", new JsonObject());
        JsonObject hypixel = modules.getAsJsonObject("HYPIXEL Mods");
        if (!(hypixel.get("options") instanceof JsonObject)) hypixel.add("options", new JsonObject());
        JsonObject options = hypixel.getAsJsonObject("options");
        if (!options.has("Bed Wars Height Limit")) options.add("Bed Wars Height Limit", old);
    }

    /** 1.4.5 moved the HideChatIndicators module into a Chat option; keeps whatever the user had. */
    static void migrateChat(JsonObject modules) {
        JsonElement indicators = legacy(modules, "HideChatIndicators", "enabled");
        if (indicators == null) return;
        if (!(modules.get("Chat") instanceof JsonObject)) modules.add("Chat", new JsonObject());
        JsonObject chat = modules.getAsJsonObject("Chat");
        if (!(chat.get("options") instanceof JsonObject)) chat.add("options", new JsonObject());
        JsonObject options = chat.getAsJsonObject("options");
        if (!options.has("Hide Signing Indicators")) options.add("Hide Signing Indicators", indicators);
    }

    /**
     * 1.9.0 folded the Chat Heads module into the Chat module's options: its on/off and its Position, Detect by name and Keep text
     * aligned options carry over. The old entry is dropped once read; what Chat already saved wins, so a config an older client
     * re-saved with the old entry does not undo it. An older client reading the new file finds no Chat Heads entry and uses its defaults.
     */
    static void migrateChatHeads(JsonObject modules) {
        if (!(modules.remove("Chat Heads") instanceof JsonObject heads)) return;
        if (!(modules.get("Chat") instanceof JsonObject)) modules.add("Chat", new JsonObject());
        JsonObject chat = modules.getAsJsonObject("Chat");
        if (!(chat.get("options") instanceof JsonObject)) chat.add("options", new JsonObject());
        JsonObject options = chat.getAsJsonObject("options");
        carry(heads.get("enabled"), options, com.thelads.core.client.ChatHeads.ENABLED);
        if (!(heads.get("options") instanceof JsonObject old)) return;
        carry(old.get("Position"), options, com.thelads.core.client.ChatHeads.POSITION);
        carry(old.get("Detect by name"), options, com.thelads.core.client.ChatHeads.BY_NAME);
        carry(old.get("Keep text aligned"), options, com.thelads.core.client.ChatHeads.ALIGNED);
    }

    private static void carry(JsonElement value, JsonObject options, String key) {
        if (value != null && !options.has(key)) options.add(key, value);
    }

    /**
     * 1.7.0 merged ToggleSprint and ToggleSneak into one module with one HUD element. It is on if either was; each keeps its mode
     * (Sprint becomes Vanilla only when Toggle Sneak alone was on; Sneak is Toggle only when Toggle Sneak was on in Toggle mode).
     * The HUD element takes the position, lock and group of the one that was on, Toggle Sprint's when both or neither were.
     */
    static void migrateToggles(JsonObject json) {
        if (!(json.get("modules") instanceof JsonObject modules) || modules.has(ToggleSprintModule.NAME)) return;
        JsonElement sprint = modules.remove("ToggleSprint"), sneak = modules.remove("ToggleSneak");
        if (sprint == null && sneak == null) return;
        boolean sprintOn = bool(legacy(modules(sprint), "enabled")), sneakOn = bool(legacy(modules(sneak), "enabled"));
        JsonObject merged = new JsonObject(), options = new JsonObject();
        merged.addProperty("enabled", sprintOn || sneakOn);
        options.addProperty("Sprint", sneakOn && !sprintOn ? ToggleSprintModule.VANILLA : number(legacy(modules(sprint), "options", "Mode")));
        options.addProperty("Sneak", sneakOn && number(legacy(modules(sneak), "options", "Mode")) == 0 ? ToggleSprintModule.TOGGLE : 1);
        JsonElement pause = legacy(modules(sprint), "options", "Disable on sneak");
        if (pause != null) options.add("Pause sprint while sneaking", pause);
        merged.add("options", options);
        merged.addProperty("favorite", bool(legacy(modules(sprint), "favorite")) || bool(legacy(modules(sneak), "favorite")));
        modules.add(ToggleSprintModule.NAME, merged);
        if (!(json.get("hud") instanceof JsonObject hud)) return;
        String kept = sneakOn && !sprintOn ? "ToggleSneak" : "ToggleSprint", dropped = kept.equals("ToggleSprint") ? "ToggleSneak" : "ToggleSprint";
        if (hud.get("positions") instanceof JsonObject positions) {
            JsonElement position = positions.remove(kept);
            positions.remove(dropped);
            if (position != null) positions.add(ToggleSprintModule.NAME, position);
        }
        java.util.List<JsonArray> lists = new java.util.ArrayList<>();
        if (hud.get("locked") instanceof JsonArray locked) lists.add(locked);
        if (hud.get("groups") instanceof JsonArray groups) for (JsonElement group : groups) if (group instanceof JsonArray names) lists.add(names);
        for (JsonArray names : lists) for (int i = names.size() - 1; i >= 0; i--) {
            String name = names.get(i).isJsonPrimitive() ? names.get(i).getAsString() : "";
            if (name.equals(kept)) names.set(i, new com.google.gson.JsonPrimitive(ToggleSprintModule.NAME));
            else if (name.equals(dropped)) names.remove(i);
        }
    }

    private static JsonArray ints(int... values) { JsonArray array = new JsonArray(); for (int value : values) array.add(value); return array; }
    private static HudSettings.Axis axis(JsonArray a) {
        int ref = a.get(0).getAsInt(), pin = a.get(1).getAsInt();
        if (ref < 0 || ref > 2 || pin < 0 || pin > 2) throw new IllegalArgumentException("anchor point");
        return new HudSettings.Axis(ref, pin, a.get(2).getAsInt(), a.size() > 3 ? a.get(3).getAsInt() : 0);
    }

    private static JsonObject modules(JsonElement module) { return module instanceof JsonObject object ? object : null; }
    private static boolean bool(JsonElement value) { try { return value != null && value.getAsBoolean(); } catch (RuntimeException e) { return false; } }
    private static int number(JsonElement value) { try { return value == null ? 0 : value.getAsInt(); } catch (RuntimeException e) { return 0; } }

    /**
     * 1.7.0 builds Dynamic Lights in, on as the LambDynamicLights it replaces was. Until then nobody could change the module
     * (its card showed that mod's own settings), so a state saved without a change holds only the old defaults: drop it.
     */
    static void migrateDynamicLights(JsonObject modules) {
        dropUnchanged(modules, "DynamicLights");
        // 1.8.5 builds Not Enough Animations in (1.20.1), on as the mod it replaces was: the same rule.
        dropUnchanged(modules, com.thelads.core.modules.NotEnoughAnimationsModule.NAME);
    }

    /**
     * 1.9.0 defaults Autohide to off: configs saved with the old default (lastModified 0 or missing) migrate
     * to enabled=false; explicit player changes are kept.
     */
    static void migrateAutohide(JsonObject modules) {
        if (!(modules.get("Autohide") instanceof JsonObject autohide)) return;
        JsonElement changed = autohide.get("lastModified");
        if (changed == null || (changed.isJsonPrimitive() && changed.getAsJsonPrimitive().isNumber() && changed.getAsLong() == 0)) {
            autohide.addProperty("enabled", false);
        }
    }

    private static void dropUnchanged(JsonObject modules, String name) {
        JsonElement changed = legacy(modules, name, "lastModified");
        if (modules.get(name) instanceof JsonObject
            && (changed == null || changed.isJsonPrimitive() && changed.getAsJsonPrimitive().isNumber() && changed.getAsLong() == 0))
            modules.remove(name);
    }

    private static JsonElement legacy(JsonObject root, String... path) {
        JsonElement value = root;
        for (String key : path) {
            if (!(value instanceof JsonObject) || !((JsonObject) value).has(key)) return null;
            value = ((JsonObject) value).get(key);
        }
        return value;
    }

    private static Set<String> readHudNames(com.google.gson.JsonElement value) {
        Set<String> names=new java.util.LinkedHashSet<>();
        if(value!=null&&value.isJsonArray())for(var name:value.getAsJsonArray()){
            if(names.size()>=256)break;
            if(name.isJsonPrimitive()&&name.getAsJsonPrimitive().isString())names.add(name.getAsString());
        }
        return names;
    }

    public static boolean has197PresetApplied(JsonObject json) {
        return json != null
            && json.has(PRESET_197_FLAG)
            && json.get(PRESET_197_FLAG).isJsonPrimitive()
            && json.get(PRESET_197_FLAG).getAsBoolean();
    }

    /** Resets all modules and HUD settings to the shipped 1.9.7 preset and saves immediately. */
    public static void resetTo197PresetAndSave() {
        unmanagedModules.clear();
        ModuleManager.getInstance().resetToDefaults();
        HudSettings.getInstance().resetToDefaults();
        SkinLayersLodMigration.migrate(null);
        save();
    }

    public static boolean needsMigrationSave(JsonObject json) {
        if (json == null) return false;
        if (!json.has(SkinLayersLodMigration.FLAG) || !json.get(SkinLayersLodMigration.FLAG).getAsBoolean()) {
            return true;
        }
        if (json.get("modules") instanceof JsonObject modules) {
            if (!modules.has(ToggleSprintModule.NAME) && (modules.has("ToggleSprint") || modules.has("ToggleSneak"))) return true;
            if (legacy(modules, "HideChatIndicators", "enabled") != null) return true;
            if (modules.has("Chat Heads") || modules.has("ParticleBudget") || modules.has("RenderScale") || modules.has("UnfocusedFpsCap")) return true;
            if (modules.has("ToggleNametags") && !modules.has("Nametags")) return true;
            if (modules.get("DiscordRPC") instanceof JsonObject discord && discord.get("options") instanceof JsonObject opts && opts.has("Share activity")) return true;
            if (modules.has(com.thelads.core.client.DamageTilt.OLD_NAME)) return true;
            if (modules.get(com.thelads.core.client.DamageTilt.MODULE) instanceof JsonObject tilt && (!(tilt.get("options") instanceof JsonObject o) || !o.has("Directional"))) return true;
            for (String oldHypixel : new String[]{"Auto GG", "Auto Friend", "Auto Tip", "Auto Play Again", "Auto Who", "Chat Cleanup"}) {
                if (modules.has(oldHypixel)) return true;
            }
        }
        if (json.get("hud") instanceof JsonObject hud) {
            if (!hud.has("shadowOnDefault") || !hud.has("hudFpsCapOnDefault") || !hud.has(HUD_1910_FLAG) || !hud.has(F3_1911_FLAG) || !hud.has(KEYSTROKES_1912_FLAG) || !hud.has(KEYSTROKES_1914_FLAG) || !hud.has(CLOUD_HEIGHT_1914_FLAG) || !hud.has(MOB_KILL_BANNER_1914_FLAG)) return true;
        }
        return false;
    }

    public static void load() {
        java.nio.file.Path path = getConfigFile().toPath().toAbsolutePath();
        boolean backedUp = PackProfile.backUp(path);
        loadFile();
        if (backedUp) PackProfile.applyDefaultsOnce(path);
    }

    private static void loadFile() {
        File configFile = getConfigFile();
        if (!configFile.exists()) {
            if (testConfigFile == null) {
                resetTo197PresetAndSave();
            } else {
                SkinLayersLodMigration.migrate(null);
            }
            return;
        }
        JsonObject loaded;
        try (InputStreamReader reader = new InputStreamReader(
                new FileInputStream(configFile), StandardCharsets.UTF_8)) {
            loaded = GSON.fromJson(reader, JsonObject.class);
        } catch (com.google.gson.JsonSyntaxException | IllegalStateException e) {
            System.err.println("Failed to load config");
            e.printStackTrace();
            // Unreadable (cut short, hand-edited): keep a copy, then start like a new install (whose defaults are saved over it).
            if (!keepCopy(configFile)) return;
            loaded = null;
        } catch (Exception e) {
            System.err.println("Failed to load config");
            e.printStackTrace();
            return;
        }
        // 1.9.7 one-time migration: override pre-1.9.7 module & HUD settings into the new 1.9.7 default preset.
        if (!has197PresetApplied(loaded) && (testConfigFile == null || (loaded != null && loaded.has("enforce197PresetMigration")))) {
            resetTo197PresetAndSave();
            return;
        }
        try {
            boolean dirty = needsMigrationSave(loaded);
            applyJson(loaded);
            if (PackProfile.active() || dirty && testConfigFile == null) { // a pack writes its locked HUD back at once
                save();
            }
        } catch (RuntimeException e) {
            // A value this build can't apply must not stop every version from starting: keep the file as it was, save what applied.
            System.err.println("Failed to apply config");
            e.printStackTrace();
            if (keepCopy(configFile) && testConfigFile == null) save();
        }
    }

    /** Copies {@code file} to "<name>.corrupt-<date-time>" beside it, before a save replaces it; false when it couldn't. */
    private static boolean keepCopy(File file) {
        try {
            Path copy = file.toPath().resolveSibling(file.getName() + ".corrupt-"
                + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
            Files.copy(file.toPath(), copy, StandardCopyOption.REPLACE_EXISTING);
            System.err.println("Kept the config Lads could not use as " + copy);
            return true;
        } catch (IOException | RuntimeException e) {
            e.printStackTrace();
            return false;
        }
    }

    /** A module's saved on/off, read before modules exist: for features set up once at startup (Jasione). */
    public static boolean savedEnabled(String module, boolean fallback) {
        if (!PackProfile.allows(module)) return false;
        File configFile = getConfigFile();
        if (!configFile.exists()) return fallback;
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(configFile), StandardCharsets.UTF_8)) {
            JsonObject root = GSON.fromJson(reader, JsonObject.class);
            if (testConfigFile == null && !has197PresetApplied(root)) {
                return fallback;
            }
            if (com.thelads.core.modules.AsyncModule.NAME.equals(module) && !bool(root.get(ASYNC_OPT_IN_FLAG))) return false;
            JsonElement enabled = legacy(root, "modules", module, "enabled");
            return enabled == null ? fallback : enabled.getAsBoolean();
        } catch (Exception e) {
            return fallback;
        }
    }

    /** The saved NVIDIA Reflex choice (0 off, 1 on, 2 on + boost), read before modules exist; 0 while Low Latency is off. */
    public static int savedReflexMode() {
        File configFile = getConfigFile();
        if (!configFile.exists()) return 0;
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(configFile), StandardCharsets.UTF_8)) {
            return reflexMode(GSON.fromJson(reader, JsonObject.class));
        } catch (Exception e) {
            return 0;
        }
    }

    private static int reflexMode(JsonObject root) {
        String module = com.thelads.core.modules.LowLatencyModule.NAME;
        if (!PackProfile.allows(module) || testConfigFile == null && !has197PresetApplied(root)
            || !bool(legacy(root, "modules", module, "enabled"))) return 0;
        int mode = number(legacy(root, "modules", module, "options", com.thelads.core.modules.LowLatencyModule.REFLEX));
        return mode == 1 || mode == 2 ? mode : 0;
    }

    /** Every saved Performance switch by option name, read before modules exist (Lads Speed); empty without a usable save. */
    public static Map<String, Boolean> savedPerformanceSwitches() {
        File configFile = getConfigFile();
        if (!configFile.exists()) return Map.of();
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(configFile), StandardCharsets.UTF_8)) {
            return performanceSwitches(GSON.fromJson(reader, JsonObject.class));
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static Map<String, Boolean> performanceSwitches(JsonObject root) {
        String module = com.thelads.core.modules.PerformanceManagerModule.NAME;
        if (!PackProfile.allows(module) || testConfigFile == null && !has197PresetApplied(root)
            || !(legacy(root, "modules", module, "options") instanceof JsonObject options)) return Map.of();
        Map<String, Boolean> switches = new java.util.HashMap<>();
        for (String name : options.keySet()) {
            if (options.get(name).isJsonPrimitive() && options.getAsJsonPrimitive(name).isBoolean()) switches.put(name, options.get(name).getAsBoolean());
        }
        return switches;
    }

    /** Writes the config now. Anything {@link #saveLater} still holds is older than this snapshot and is dropped. */
    /** Whether this game version already had its one-time Emotes key clash fix (EmoteKeys). */
    public static boolean emoteKeyClashResolved(String version) { return emoteKeysResolved.contains(version); }

    /** Marks this game version's Emotes key clash fix done, once; saves. */
    public static void markEmoteKeyClashResolved(String version) { if (emoteKeysResolved.add(version)) save(); }

    public static void save() {
        String json = GSON.toJson(toJson());
        write(json, sequence.incrementAndGet(), testConfigFile);
    }

    /**
     * For changes made while playing (Toggle Sprint/Sneak): the state is serialised now, on the calling thread, and written by a
     * background thread half a second later, so a burst of toggles costs one disk write and none of it on the render thread.
     * {@link #flush} (also run at JVM exit) writes whatever is still waiting.
     */
    public static void saveLater() {
        String json = GSON.toJson(toJson());
        long order = sequence.incrementAndGet();
        synchronized (LATER) {
            boolean waiting = latestJson != null;
            latestJson = json;
            latestTargetFile = testConfigFile;
            latestOrder = order;
            if (waiting) return;
            if (writer == null) {
                writer = Executors.newSingleThreadScheduledExecutor(task -> {
                    Thread thread = new Thread(task, "Lads config writer");
                    thread.setDaemon(true);
                    return thread;
                });
                Runtime.getRuntime().addShutdownHook(new Thread(ConfigManager::flush, "Lads config flush"));
            }
            writer.schedule(ConfigManager::flush, 500, TimeUnit.MILLISECONDS);
        }
    }

    /** Writes the config {@link #saveLater} is holding, if any. */
    public static void flush() {
        String json;
        File target;
        long order;
        synchronized (LATER) {
            json = latestJson;
            target = latestTargetFile;
            order = latestOrder;
            latestJson = null;
            latestTargetFile = null;
        }
        if (json != null) write(json, order, target);
    }

    /** Atomic replace; a snapshot older than one already written is skipped, so a late background write never undoes a newer save. */
    private static volatile boolean suspendWrites;

    /** While true nothing reaches the config file: a server's game profile (Lads API) lives in memory only and is restored on drop. */
    public static void suspendWrites(boolean suspend) {
        suspendWrites = suspend;
    }

    private static synchronized void write(String json, long order, File explicitTestFile) {
        if (suspendWrites && explicitTestFile == null) return;
        if (order < writtenOrder) return;
        writtenOrder = order;
        File configFile = explicitTestFile != null ? explicitTestFile : getConfigFile();
        writeAtomic(configFile, json);

        if (explicitTestFile != null || testConfigFile != null) return;
        Boolean async = null;
        int reflex = 0;
        String speed = "";
        try {
            JsonObject root = GSON.fromJson(json, JsonObject.class);
            async = PackProfile.allows(com.thelads.core.modules.AsyncModule.NAME) && bool(root.get(ASYNC_OPT_IN_FLAG))
                && bool(legacy(root, "modules", com.thelads.core.modules.AsyncModule.NAME, "enabled"));
            reflex = reflexMode(root);
            speed = Speed.gateLine(performanceSwitches(root));
            writeMixinGates(gatesDir(configFile), async, reflex, speed);
        } catch (Exception ignored) {}

        // Mirror to shared, global root, local instance, and all other Lads Client instances
        try {
            Path primaryPath = configFile.toPath().toAbsolutePath().normalize();
            for (File target : ClientPaths.getMirrorTargetsForSharedFile("thelads_config.json")) {
                Path targetPath = target.toPath().toAbsolutePath().normalize();
                if (!targetPath.equals(primaryPath)) {
                    writeAtomic(target, json);
                    if (async != null) writeMixinGates(gatesDir(target), async, reflex, speed);
                }
            }
        } catch (Exception ignored) {}
    }

    /** The game's {@code config} folder for a config json: {@code <game>/config}, a pack's json already sits below it. */
    private static File gatesDir(File json) {
        File parent = json.getAbsoluteFile().getParentFile();
        return "thelads-pack".equals(parent.getName()) ? parent.getParentFile() : new File(parent, "config");
    }

    /**
     * Saved state that decides which mixins apply, where the launcher's class cache (TheLadsBoost) keys on it: files in the
     * game's {@code config} folder with "mixin" in the name. Written only on change, never into a folder that doesn't exist.
     * True when the file held the other value.
     */
    public static boolean writeMixinGates(File configDir, boolean async) {
        return writeMixinGates(configDir, async, savedReflexMode(), Speed.gateLine(savedPerformanceSwitches()));
    }

    /**
     * Plugin time: the gate file's reflex line follows the saved setting, also when the config was changed outside the game
     * (nothing else writes the file before the next save). True when it was rewritten: the mixins follow one start later.
     */
    public static boolean syncReflexGate(File configDir, int reflex) {
        try {
            File file = new File(configDir, "thelads-mixin-gates.properties");
            String old = file.isFile() ? Files.readString(file.toPath(), StandardCharsets.UTF_8) : "";
            if (old.contains("reflex=" + reflex + "\n") || reflex == 0 && !old.contains("reflex=")) return false;
            writeMixinGates(configDir, old.contains("async=true"), reflex, gateSpeed(old));
            return true;
        } catch (Exception e) {
            return false; // never break launching
        }
    }

    /** {@link #syncReflexGate} for the Lads Speed switches ({@link Speed#gateLine}). */
    public static boolean syncSpeedGate(File configDir) {
        try {
            File file = new File(configDir, "thelads-mixin-gates.properties");
            String old = file.isFile() ? Files.readString(file.toPath(), StandardCharsets.UTF_8) : "";
            String speed = Speed.gateLine(savedPerformanceSwitches());
            if (speed.equals(gateSpeed(old))) return false;
            writeMixinGates(configDir, old.contains("async=true"), old.contains("reflex=2") ? 2 : old.contains("reflex=1") ? 1 : 0, speed);
            return true;
        } catch (Exception e) {
            return false; // never break launching
        }
    }

    private static String gateSpeed(String gates) {
        for (String line : gates.split("\n")) if (line.startsWith("speed=")) return line.substring(6).trim();
        return "";
    }

    private static boolean writeMixinGates(File configDir, boolean async, int reflex, String speed) {
        try {
            if (!configDir.isDirectory()) return false;
            File file = new File(configDir, "thelads-mixin-gates.properties");
            String content = "async=" + async + "\nreflex=" + reflex + "\n" + (speed.isEmpty() ? "" : "speed=" + speed + "\n");
            boolean existed = file.isFile();
            if (!existed && !async && reflex == 0 && speed.isEmpty()) return false; // no file = the defaults, so an update costs no second cache rebuild
            if (existed && content.equals(Files.readString(file.toPath(), StandardCharsets.UTF_8))) return false;
            writeAtomic(file, content);
            return existed;
        } catch (Exception e) {
            return false; // never break saving or launching
        }
    }

    private static void writeAtomic(File destinationFile, String content) {
        if (destinationFile == null) return;
        try {
            Path destination = destinationFile.toPath().toAbsolutePath();
            Path parent = destination.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temporary = null;
            try {
                temporary = Files.createTempFile(parent, ".lads-config-", ".tmp");
                Files.writeString(temporary, content, StandardCharsets.UTF_8);
                try {
                    Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                e.printStackTrace();
            } finally {
                if (temporary != null) try { Files.deleteIfExists(temporary); } catch (IOException ignored) {}
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
