package com.thelads.core.client.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Where each Lads module sits in the menu: its category, its fold-out group there, and the modules that share one row. */
public final class ModuleGroups {
    public record Group(String category, String title, List<String> members) {
        /** Fold state key; a category with one group has no fold to remember. */
        public String key() { return category + "/" + title; }
    }
    /** Modules shown as one row whose settings page has a tab for each. They stay separate modules: saved settings, Hypixel rules and server policies go by module name. */
    public record Bundle(String title, List<String> members) {}

    public static final String HOME = "Home", ALL = "All", HUD = "HUD", PERFORMANCE = "Performance", SERVER = "Server", HYPIXEL = "Hypixel", CLIENT = "Client", OTHER = "Other";
    public static final String TITLE_SCREEN = "TitleScreen";
    public static final List<String> CATEGORIES = List.of(HOME, ALL, HUD, "Combat", "Visuals", "Inventory", "Camera & Input", "Sound", CLIENT, PERFORMANCE, SERVER, HYPIXEL);
    private static final Map<String, String> ICONS = Map.ofEntries(Map.entry(HOME, "home"), Map.entry(ALL, "folders"), Map.entry(HUD, "layout"),
        Map.entry("Combat", "trophy"), Map.entry("Visuals", "eye"), Map.entry("Inventory", "box"), Map.entry("Camera & Input", "camera"), Map.entry("Sound", "volume"),
        Map.entry(CLIENT, "computer"), Map.entry(PERFORMANCE, "bolt"), Map.entry(SERVER, "server"), Map.entry(HYPIXEL, "globe"));
    private static final Map<String, String> SHORT = Map.of("Inventory", "Items", "Camera & Input", "Camera", PERFORMANCE, "Perf");
    /** Home's first rows while the player has no favorites or recent modules yet. */
    public static final List<String> POPULAR = List.of("Zoom", "Fullbright", "Toggle Sprint & Sneak", "Keystrokes", "FPS", "Coordinates", "Crosshair Tweaks", "Minimap", "KillBanner");

    public static final List<Group> GROUPS = List.of(
        new Group(HUD, "Player", List.of("Health", "Hunger", "XP", "Hearts", "ArmorHUD", "Protection", "Potion Effects", "PotionCounter", "Paperdoll", "PlayerHead", "InventoryHUD", "DeathInfo", "HorseStats")),
        new Group(HUD, "Position & Maps", List.of("Coordinates", "Direction", "CompassStrip", "Biome", "ViewAngles", "PortalCoordinates", "Speed", "BlockInfo", "BlockAbove", "BlockCounter", "Light Overlay", "Minimap", "XaeroMinimap", "DungeonMap")),
        new Group(HUD, "Time", List.of("Clock", "Stopwatch", "Day", "Time", "Playtime", "Session Stats", "SkyBlockTimers", "Cooldowns")),
        new Group(HUD, "System & Server", List.of("FPS", "TPS", "PingHUD", "Memory", "SystemResources", "ServerAddress", "PlayerCounter", "EntityCounter", "ShaderPack", "TexturePacks")),
        new Group(HUD, "PvP", List.of("Keystrokes", "CPS", "ReachDisplay", "ComboCounter", "PvPInfo", "HitIndicator", "DamageIndicator", "JumpReset", "TotemPopCounter", "MouseTrail")),
        new Group(HUD, "Items", List.of("ItemCounter", "ItemTracker", "HeldItemLore")),
        new Group(HUD, "Game Screens", List.of("Chat", "Scoreboard", "TabList", "BossBar", "Action Bar", "Subtitles", "TitleTweaker", "ToastControl", "VanillaHUD", "Jade", "Autohide", "Lads Badge")),
        new Group(HUD, "Custom & Media", List.of("CustomText", "CustomShape", "CustomImage", "MediaPlayer", "Voice Chat", "Voice Chat Group")),
        new Group("Combat", "Feedback", List.of("KillBanner", "Hit Color", "Damage Tint", "Damage Tilt", "Totem Animation", "Hide Mob Deaths")),
        new Group("Combat", "Aim & Targets", List.of("Crosshair Tweaks", "Block Overlay", "Hitboxes", "Mob Overlay", "Mob Size", "Nametag Health")),
        new Group("Combat", "Animations", List.of("1.7 Animations", "LegacySwing", "NotEnoughAnimations")),
        new Group("Combat", "Game Modes", List.of("Bed Colors", "MLG Cobweb", "TNT Timer", "UHC Overlay")),
        new Group("Visuals", "Light & Color", List.of("Fullbright", "ColorSaturation", "DynamicLights", "Glint Colorizer", "Dark Mode")),
        new Group("Visuals", "World", List.of("Time Changer", "Weather Changer", "Fog Customizer", "Cloud Height", "Hide Clouds", "CustomSky", "HideFoliage", "ClearGlass", "ChunkAnimator", "Chunk Borders")),
        new Group("Visuals", "Screen Effects", List.of("MotionBlur", "MenuBlur", "Overlays", "Render Tweaks", "Raised")),
        new Group("Visuals", "Dropped Items", List.of("Item Physics", "Loot Beams", "Item Despawn", "Custom Item Textures")),
        new Group("Visuals", "Players & Mobs", List.of("Nametags", "SkinLayers", "Wavy Capes", "Cosmetics", "Nick Hider", "Mount Opacity", "Smooth Movement", "Player LOD")),
        new Group("Inventory", "Inventory", List.of("Inventory Search", "Inventory Move", "Armor Swap", "Slot Lock", "StackRefill", "Elytra Swap", "DropConfirmation", "Survival Guards")),
        new Group("Inventory", "Containers", List.of("Container QoL", "Container Sorting", "MouseTweaks", "ShulkerBoxUtils", "Ender Chest Peek", "Keep Cursor Position", "KeepUIOpen")),
        new Group("Inventory", "Tooltips & Info", List.of("EnhancedTooltips", "EnhancedToolbars", "Scrollable Tooltips", "AppleSkin", "NumericalEnchantments", "JEI (Just Enough Items)")),
        new Group("Camera & Input", "Camera", List.of("Zoom", "Custom FOV", "Freelook", "ViewModel", "AutoPerspective", "VerticalBobbing")),
        new Group("Camera & Input", "Input", List.of("Toggle Sprint & Sneak", "ScrollTweaks", "Low Latency", "SmoothHotbar", "Offhand Key", "Creative Fly Boost", "Auto Text")),
        new Group("Sound", "Sound", List.of("Sound Volumes", "Sound Filters", "Audio Engine", "Combo Sounds", "Oof Mod", "Mumble Link")),
        new Group(CLIENT, "Menus & Window", List.of(TITLE_SCREEN, "GUI Scale", "ConfirmDisconnect", "Resourcify", "BetterF3", "BetterStats", "ModernAdvancements", "Link Preview", "Unlimited Command Length")),
        new Group(CLIENT, "Tools", List.of("SurvivalTweaks", "Breeding Timer", "Schematic Visualizer", "WorldEdit CUI", "BetterScreenshots", "Flashback Settings")),
        new Group(CLIENT, "Files & Safety", List.of("AutoBackup", "LogPruner")),
        new Group(PERFORMANCE, PERFORMANCE, List.of("Performance", "DynamicFPS", "UnfocusedFpsCap", "Exordium", "BetterResolution", "ScalableLux", "FarBlockEntities", "EntityCulling", "Lithium", "FerriteCore", "Async", "Smooth Singleplayer", "Threads", "Jasione", "OptiFine189")),
        new Group(SERVER, SERVER, List.of("PingView", "AutoReconnect", "Quick Reconnect", "SignalLoss", "IgnorePacketErrors", "DiscordRPC", "Server Control", "Server Notification Actions", "XaeroWorldmap")),
        new Group(HYPIXEL, HYPIXEL, List.of("HYPIXEL Mods", "Quickplay", "Nick Detector", "SkyBlock Suite")));

    public static final List<Bundle> BUNDLES = List.of(
        new Bundle("Damage Effects", List.of("Hit Color", "Damage Tint", "Damage Tilt")),
        new Bundle("Time & Weather", List.of("Time Changer", "Weather Changer")),
        new Bundle("Old Animations", List.of("1.7 Animations", "LegacySwing")),
        new Bundle("Block Info", List.of("BlockInfo", "BlockAbove", "BlockCounter", "Light Overlay")));

    private static final Map<String, Group> GROUP_OF = new HashMap<>();
    private static final Map<String, Bundle> BUNDLE_OF = new HashMap<>();
    static {
        for (Group group : GROUPS) for (String member : group.members()) GROUP_OF.put(member, group);
        for (Bundle bundle : BUNDLES) for (String member : bundle.members()) BUNDLE_OF.put(member, bundle);
    }
    /** Groups whose fold is the opposite of their default (saved with the config). */
    private static final Set<String> FLIPPED = new HashSet<>();

    private ModuleGroups() {}

    public static Group groupOf(String module) { return GROUP_OF.get(module); }
    public static Bundle bundleOf(String module) { return BUNDLE_OF.get(module); }
    public static String icon(String category) { return ICONS.get(category); }
    public static String shortLabel(String category) { return SHORT.getOrDefault(category, category); }
    /** What the player reads for a module whose saved name is not a word. */
    public static String label(String module) {
        return TITLE_SCREEN.equals(module) ? "Title Screen" : com.thelads.core.modules.SkinLayersModule.NAME.equals(module) ? "3D Skin Layers" : module;
    }
    /** A module's category; null when no group lists it, and the caller decides by its own category. */
    public static String categoryOf(String module) {
        Group group = groupOf(module);
        return group == null ? null : group.category();
    }
    public static List<Group> groupsIn(String category) {
        List<Group> found = new ArrayList<>();
        for (Group group : GROUPS) if (group.category().equals(category)) found.add(group);
        return found;
    }
    public static boolean isOpen(String key, boolean byDefault) { return FLIPPED.contains(key) != byDefault; }
    public static void toggle(String key) { if (!FLIPPED.remove(key)) FLIPPED.add(key); }
    public static Set<String> flipped() { return Set.copyOf(FLIPPED); }
    public static void setFlipped(Iterable<String> keys) {
        FLIPPED.clear();
        for (String key : keys) FLIPPED.add(key);
    }

    /** The modules menu's tabs. Yours lists what is on (favorites first); the other seven each hold one or more categories. */
    public static final String YOURS = "Yours";
    public static final List<String> TABS = List.of(YOURS, HUD, "Combat", "World", "Items", "Controls", "Sound", "Game");
    private static final Map<String, String> TAB_OF = Map.ofEntries(Map.entry(HOME, YOURS), Map.entry(ALL, ALL), Map.entry(HUD, HUD),
        Map.entry("Combat", "Combat"), Map.entry("Visuals", "World"), Map.entry("Inventory", "Items"), Map.entry("Camera & Input", "Controls"),
        Map.entry("Sound", "Sound"), Map.entry(CLIENT, "Game"), Map.entry(PERFORMANCE, "Game"), Map.entry(SERVER, "Game"), Map.entry(HYPIXEL, "Game"));
    private static final Map<String, String> TAB_SHORT = Map.of("Controls", "Keys", "Combat", "PvP");
    /** The tab a category's modules show in (Home is Yours; All stays the All view). */
    public static String tabOf(String category) { return TAB_OF.getOrDefault(category, "Game"); }
    /** A tab from a tab or an old category name, in any case ("page:Visuals" opens World); null for neither. */
    public static String tabFor(String name) {
        if (name == null) return null;
        for (String tab : TABS) if (tab.equalsIgnoreCase(name.trim())) return tab;
        if (ALL.equalsIgnoreCase(name.trim())) return ALL;
        for (String category : CATEGORIES) if (category.equalsIgnoreCase(name.trim())) return tabOf(category);
        return null;
    }
    /** A tab's label where the tab row is short of room. */
    public static String shortTab(String tab) { return TAB_SHORT.getOrDefault(tab, tab); }
}
