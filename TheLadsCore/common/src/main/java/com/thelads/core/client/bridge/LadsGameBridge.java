package com.thelads.core.client.bridge;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Universal game state bridge allowing HUD elements in :common to query game state
 * without direct compile-time coupling to version-specific Minecraft classes.
 */
public interface LadsGameBridge {
    class Holder {
        private static volatile LadsGameBridge instance = new DefaultGameBridge();
    }

    static LadsGameBridge get() {
        return Holder.instance;
    }

    static void set(LadsGameBridge bridge) {
        if (bridge != null) {
            Holder.instance = bridge;
            com.thelads.core.client.HypixelSafetyManager.bumpEpoch();
        }
    }

    default String getDimensionId() { return ""; }
    /** Kill Banner picker: plays a skin's one-kill sound ("reaver", "rogue"; "base" the plain chime) as a preview. */
    default void previewKillBannerSound(String skin, float volume) {}
    /** The game's master volume, 0 to 1 (uploaded sounds play at their module's volume times this). */
    default float getMasterVolume() { return 1f; }
    /** An open-file dialog for an uploaded sound (.mp3/.wav); completes off the game thread, with null when cancelled. */
    default java.util.concurrent.CompletableFuture<java.nio.file.Path> chooseSoundFile() {
        return com.thelads.core.client.util.FileDialogs.openFile("Choose a sound (MP3 or WAV)", "Sounds (MP3, WAV)", "mp3", "wav");
    }
    /** The game's own file dialog, which FileDialogs opens off Windows (SDL on 26.x, tinyfd on 1.20.1; AWT, files only, here). */
    default java.util.concurrent.CompletableFuture<java.nio.file.Path> gameFileDialog(String title, boolean folder, String filterName, String... extensions) {
        return com.thelads.core.client.util.FileDialogs.awt(title, folder, filterName, extensions);
    }
    /**
     * An open-file dialog for a picture (.png/.jpg), Crosshair Tweaks' own background; completes off the game thread, with null when
     * cancelled. Each version opens the same dialog its sound upload uses.
     */
    default java.util.concurrent.CompletableFuture<java.nio.file.Path> chooseImageFile() {
        return com.thelads.core.client.util.FileDialogs.openFile("Choose a picture (PNG or JPG)", "Pictures (PNG, JPG)", "png", "jpg", "jpeg");
    }
    /** Combo Sounds' built-in sound when a step has no upload: a note block pling at {@code pitch}. */
    default void playComboSound(float pitch, float volume) {}
    /** Combo Sounds' built-in bow sounds when none is picked: the level-up chime for a long shot, a high anvil clink for a headshot. */
    default void playBowSound(boolean headshot, float volume) {}
    default String getServerAddress() { return "Singleplayer"; }
    /**
     * Disconnects from the current world / server with a custom title and reason message,
     * returning to the title/multiplayer screen and displaying the disconnection reason.
     */
    default void disconnectWithReason(String title, String message) {}
    /**
     * Clears any active or lingering downloaded server resource packs and restores
     * the player's vanilla/client resource packs.
     */
    default void clearServerResourcePacks() {}
    default String getItemCountText(int selection) { return "Items: 0"; }
    /** Total block count of held item type in hotbar slots 0..8, or -1 if not holding a block. */
    default int getHeldItemBlockCount() { return -1; }
    /** Total count of placeable blocks in hotbar slots 0..8, or -1 if unavailable. */
    default int getHotbarBlockCount() { return 0; }
    default String getRecentReachText() { return "Reach: --"; }
    /** The logged-in local player's username; empty when not playing or unavailable. */
    default String getPlayerName() { return ""; }

    /** The signed-in account, also outside a world. The token only ever goes to Mojang (CosmeticsLink's join), never logged. */
    record Session(java.util.UUID uuid, String name, String accessToken) {
        @Override public String toString() { return "Session[" + name + "]"; }
    }

    /** The game's session (User / Session object); null when unavailable. Any thread: it only reads the account fields. */
    default Session session() { return null; }

    boolean isIngame();

    int getFps();

    /**
     * Number of rendered chunks/sections currently in view, matching F3's "C: <rendered>" count.
     * 0 when unavailable or outside a world.
     */
    default int getRenderedChunks() { return 0; }

    boolean hasPlayer();

    /** True only for a connected native HUD player renderer. */
    default boolean hasPaperDollRenderer() { return false; }

    int getPlayerX();

    int getPlayerY();

    int getPlayerZ();

    String getBiomeName();

    /** Full namespaced biome ID, or null when unavailable. */
    default String getBiomeId() { return null; }

    String getPlayerDirection();

    /** Minecraft yaw normalized to [0, 360), with 0 = south; -1 when unavailable. */
    default float getYaw() { return -1.0f; }

    /** Minecraft pitch in degrees (typically [-90, 90]); 0 when unavailable. */
    default float getPitch() { return 0.0f; }

    /** Increments every game tick (20 TPS). Used for tick-synced animations and sampling. */
    default int getClientTicks() { return (int) (System.currentTimeMillis() / 50); }

    long getDayCount();

    String getGameTime();

    float getHealth();

    float getMaxHealth();

    /** Absorption health points, or -1 when unavailable. */
    default float getAbsorption() { return -1.0f; }

    int getFoodLevel();

    /** Client-known food saturation, or -1 when unavailable. */
    default float getSaturation() { return -1.0f; }

    /** An equipped item's display name and remaining/max durability; maximum <= 0 means not damageable. */
    default boolean hasMinimap() { return false; }
    default int[] minimapSize() { return new int[]{100,100}; }
    default void positionMinimap(int x,int y) {}

    default int bossBarCount() { return 0; }

    record ArmorPiece(String name, int remaining, int maximum) {}

    /** Actual equipped armor only, in native slot order. Empty means no equipment data/items. */
    default List<ArmorPiece> getArmor() { return Collections.emptyList(); }

    /** Minecraft draws the offhand slot left of the hotbar: an item in the offhand, the right arm the main one (never on 1.8.9). */
    default boolean offhandSlotLeft() { return false; }

    /** Native sidebar display text, including team decorations / formatted score values; empty strings are valid. */
    record ScoreLine(String name, String value) {
        public ScoreLine {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
        }
    }

    /** The actual selected sidebar objective, in native display order, excluding hidden score entries. */
    record ScoreboardSnapshot(String title, List<ScoreLine> lines) {
        public ScoreboardSnapshot {
            Objects.requireNonNull(title, "title");
            lines = List.copyOf(lines);
        }
    }

    /** A Simple Voice Chat group member. */
    record VoiceMember(String name, String uuid, boolean talking, boolean disabled) {}

    /**
     * What Simple Voice Chat's own HUD would show now: icon is a GUI sprite id ("voicechat:icons/microphone", ..._whisper, _off,
     * speaker_off, disconnected) or null, and group the members of the player's group (empty outside one).
     */
    record VoiceChatState(String icon, List<VoiceMember> group) {
        public VoiceChatState {
            group = List.copyOf(group);
        }
    }

    /** Null without Simple Voice Chat (1.8.9 has none). */
    default VoiceChatState voiceChat() { return null; }

    /** Null when no sidebar objective is available. Never substitute demo data here. */
    default ScoreboardSnapshot getScoreboard() { return null; }

    int getXpLevel();

    float getXpProgress();

    /** Your latency as the tab list lists it (fake on Hypixel: see hypixel.RealPing, which the Ping HUD and PingView go through). */
    int getPing();

    /** Every tab-list row's listed latency in ms (RealPing's fake-listing check); empty when not connected. */
    default int[] getListedLatencies() { return new int[0]; }
    /** The connected server's socket address (RealPing's status ping), or null in singleplayer or when not connected. */
    default java.net.InetSocketAddress getServerSocketAddress() { return null; }
    /** Sends a line as the player would type it: a command when it starts with "/" (Hypixel mods). */
    default void sendChatLine(String text) {}
    default void displayChatMessage(String text) {}
    /** Opens the in-game chat screen pre-filled with the specified command/text. */
    default void openChatWithText(String text) {}
    /** Opens a safe external web URL (http:// or https://) in the system's default browser. */
    default void openUrl(String url) {
        if (!isSafeUrl(url)) return;
        try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(new java.net.URI(url.trim()));
            }
        } catch (Throwable ignored) {}
    }
    /** Opens a safe external web URL after showing a confirmation screen to the player. */
    default void openUrlWithConfirmation(String url) {
        openUrl(url);
    }
    static boolean isSafeUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        String clean = url.trim();
        if (!clean.regionMatches(true, 0, "http://", 0, 7) && !clean.regionMatches(true, 0, "https://", 0, 8)) {
            return false;
        }
        try {
            java.net.URI uri = java.net.URI.create(clean);
            return uri.getHost() != null && !uri.getHost().isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }
    /** Tab list / online player names on the current server; empty when not connected or unavailable. */
    default List<String> getOnlinePlayerNames() { return Collections.emptyList(); }
    /** The tab list's players other than the local one, as the server sent their profiles. */
    default List<com.thelads.core.client.hypixel.NickDetector.Profile> getTabProfiles() { return Collections.emptyList(); }
    /** Closes the game (the launcher starts what it was asked to after the exit). */
    default void quitGame() {}
    /** Displays a brief client-side system toast / notification. */
    default void showToast(String title, String message) {}
    /** Sends a plugin message (custom payload) to the server; false when this version or connection cannot (RealPing). */
    default boolean sendPluginMessage(String channel, byte[] data) { return false; }

    double getSpeed();

    default long getUsedMemoryMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
    }

    default long getMaxMemoryMb() {
        return Runtime.getRuntime().maxMemory() / (1024 * 1024);
    }

    boolean isKeyDown(String keyName);

    record PotionEffectInfo(String name, String duration, int iconIndex, String effectId, int color) {}

    default List<PotionEffectInfo> getActivePotions() {
        return Collections.emptyList();
    }

    default List<String> getActivePotionEffects() {
        return Collections.emptyList();
    }

    /** The resource packs the player picked, highest priority first, without the required or built-in ones; empty when there are none. */
    default List<String> getActiveResourcePacks() {
        return Collections.emptyList();
    }

    boolean isHudHidden();

    /** True while the F3 debug screen is open. */
    default boolean isDebugScreenOpen() { return false; }

    /** True while the resource pack screen is open in a world. */
    default boolean isPackScreenOpen() { return false; }

    /** True while the Lads friends screen is open in a world. */
    default boolean isFriendsScreenOpen() { return false; }

    /** How far the game is into its current tick (0 to 1) this frame, as vanilla's HUD reads it (paused: where it stopped). */
    default float partialTick() { return 0; }

    /** Every mod container Fabric loaded in this process, nested jars included; empty without a loader. */
    default List<com.thelads.core.mods.LoadedMod> loadedMods() {
        return List.of();
    }

    record DefenseEnchants(int protection, int fireProtection, int blastProtection, int projectileProtection, int featherFalling) {}

    default DefenseEnchants getDefenseEnchants() {
        return new DefenseEnchants(0, 0, 0, 0, 0);
    }

    record CooldownEntry(String name, float percent, float remainingSeconds) {}

    default boolean hasItemCooldowns() {
        return true;
    }

    default List<CooldownEntry> getActiveCooldowns() {
        return Collections.emptyList();
    }

    default double getTps() {
        return com.thelads.core.client.TpsTracker.get().getTps();
    }

    default double getCpuLoad() {
        return com.thelads.core.client.util.SystemMetrics.getCpuLoad();
    }

    default float getToughness() {
        return 0.0f;
    }

    default int getArmorValue() {
        return 0;
    }

    default int getPotionCount() {
        return 0;
    }

    default int getSoupCount() {
        return 0;
    }

    default void tickClient() {
        com.thelads.core.client.Nicknames.tick();
    }

    /** The world is hardcore (its hearts are drawn the hardcore way). */
    default boolean isHardcore() { return false; }

    /** Nothing in the 27 main inventory slots (the hotbar and armour not counted): InventoryHUD then draws nothing. */
    default boolean isMainInventoryEmpty() { return false; }
}
