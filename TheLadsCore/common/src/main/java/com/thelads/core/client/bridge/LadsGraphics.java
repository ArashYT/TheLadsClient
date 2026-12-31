package com.thelads.core.client.bridge;

import com.thelads.core.client.gui.LadsPalette;

/**
 * Universal graphics abstraction layer providing 100% rendering parity
 * across Minecraft 1.21.11 (GuiGraphics / render pipeline) and 26.2 (GuiGraphicsExtractor / Vulkan render pipeline).
 */
public interface LadsGraphics {
    void fill(int minX, int minY, int maxX, int maxY, int color);

    void drawText(String text, int x, int y, int color, boolean shadow);

    default void drawText(String text, int x, int y, int color) {
        drawText(text, x, y, color, com.thelads.core.config.HudSettings.getInstance().isTextShadow());
    }

    void drawCenteredText(String text, int centerX, int y, int color, boolean shadow);

    default void drawCenteredText(String text, int centerX, int y, int color) {
        drawCenteredText(text, centerX, y, color, com.thelads.core.config.HudSettings.getInstance().isTextShadow());
    }

    int textWidth(String text);

    /** Identity changes whenever font metrics change; unknown adapters opt out of caching. */
    default Object textMetricsKey() { return null; }

    int fontHeight();

    void pushPose();

    void popPose();

    void translate(float x, float y);

    void scale(float sx, float sy);

    /** Turns the pose by {@code degrees}, clockwise on screen. */
    default void rotate(float degrees) {}

    void enableScissor(int minX, int minY, int maxX, int maxY);

    void disableScissor();

    /**
     * Draws a modal layer (dialog, popup, tooltip) so it sits in front of everything drawn before it, text and items included.
     * Versions that paint in call order just run it; 1.20.1 depth-tests its GUI (text is 0.03 and items 150 in front of the fill
     * they sit on), so each layer is lifted 400 (vanilla's tooltip depth) in front of the one before it.
     */
    default void overlay(Runnable draw) { draw.run(); }

    void blit(String texture, int x, int y, int u, int v, int width, int height);

    default void drawModIcon(String id, int x, int y, int size) {
        fill(x, y, x + size, y + size, LadsPalette.pack(0xFF3A2A55, 0xFF532131));
        drawCenteredText(id.isEmpty() ? "?" : id.substring(0, 1).toUpperCase(java.util.Locale.ROOT), x + size / 2, y + (size - fontHeight()) / 2, -1);
    }

    void drawHead(String username, String uuid, int x, int y, int size);

    /**
     * A Flaticon glyph of the atlas {@link IconAtlas} (its cell, from {@link IconAtlas#cell}) size by size at x, y, tinted by {@code color}
     * (ARGB: its alpha too). Visual only. False where the version cannot draw it; TitleScreenTheme.icon then draws its pixel icon.
     */
    default boolean drawIcon(int cell, int x, int y, int size, int color) { return false; }

    /**
     * Kill Banner picker art: a skin's settled one-kill banner ("base", "reaver" or "rogue") in one of its variants, fitted
     * and centred in the box. False where the version cannot draw it (the picker then shows the name only).
     */
    default boolean drawKillBanner(String skin, int variant, int x, int y, int width, int height) { return false; }

    /**
     * The Kill Banner settings preview: the skin's banner for 1 to 5 kills in turn, playing ({@code clock} seconds into the
     * loop), fitted into the box. Where a version cannot play it, the settled picker art.
     */
    default boolean drawKillBannerPreview(String skin, int variant, int x, int y, int width, int height, double clock) {
        return drawKillBanner(skin, variant, x, y, width, height);
    }

    /**
     * The Crosshair Tweaks settings preview: the crosshair as the game draws it with the current options (shape, size, gap,
     * colours, outline, dot, rotation, scale, opacity), centred on cx, cy. False where the version draws none (the page then shows a plain reticle).
     */
    default boolean drawCrosshairPreview(int cx, int cy) { return false; }

    /** Render the actual local player with the native entity renderer, when available. */
    default void drawPlayerModel(int x, int y, int width, int height, boolean editor) {}

    default void drawArmorItem(int index, int x, int y, boolean preview) {}

    /**
     * Draws a vanilla item icon at (x, y) representing a standard item key (e.g. "bed", "diamond_sword", "bow", etc.).
     * 16x16 pixels. Clean-room vanilla rendering across versions with no copied textures.
     */
    default void drawItemIcon(String itemKey, int x, int y) {}

    /** The left part of vanilla's hotbar frame with this many slots (each 20 px) and its right edge: 2 + 20 * slots by 22 px. */
    default void drawHotbarSlots(int x, int y, int slots) {}

    /** Armour slot 0 head to 3 feet: the worn piece with its durability bar, or a faint empty-slot icon (preview: a sample set). */
    default void drawArmorSlot(int slot, int x, int y, boolean preview) {}

    default void drawInventorySlot(int slot, int x, int y, boolean preview) {}

    /**
     * Whether map item rendering is supported on this Minecraft version.
     * True on 1.8.9 and 1.20.1, false on 26.3 where map item rendering is MISSING.
     */
    default boolean canDrawMap() {
        return false;
    }

    /**
     * Hypixel SkyBlock Dungeon map rendering: renders the player's held/inventory filled map,
     * or a preview dungeon room layout when preview is true.
     */
    default void drawMap(int x, int y, int size, boolean preview) {
        if (preview) {
            com.thelads.core.client.hud.DungeonMapHudElement.drawDungeonPreview(this, x, y, size);
        }
    }

    default void drawBossBars(int x,int y,int max,boolean names,boolean preview) {}

    /** Where drawBossBars with these arguments draws now: {minX, minY, maxX, maxY}, an empty array for nothing, null when unknown
     *  (a HUD cache then composites the whole screen). */
    default int[] bossBarsBounds(int x, int y, int max, boolean names, boolean preview) { return null; }

    /** The action bar's text width (ActionBar's message: a version's chat component, or a string with formatting codes). */
    default int actionBarWidth(Object text) { return textWidth(String.valueOf(text)); }

    /**
     * Draws the action bar's text as vanilla does, in {@code color} where the message sets none (its alpha for all of it);
     * {@code plain}: the message's own colours left out.
     */
    default void drawActionBar(Object text, int x, int y, int color, boolean shadow, boolean plain) {
        String s = String.valueOf(text);
        // A colour code also ends bold, italic and the rest: a reset (to the given colour) does the same.
        drawText(plain ? s.replaceAll("§[0-9a-fA-F]", "§r") : s, x, y, color, shadow);
    }

    /**
     * A vanilla HUD icon (hearts, armour): {@code sprite} in the GUI sprite atlas of Minecraft 1.20.2 and later ("hud/heart/full"),
     * else the same icon's region (u, v) of textures/gui/icons.png (1.8.9, 1.20.1).
     */
    default void drawGuiIcon(String sprite, int u, int v, int x, int y, int width, int height) {
        blit("minecraft:textures/gui/icons.png", x, y, u, v, width, height);
    }

    /** A GUI atlas sprite such as "voicechat:icons/microphone", size by size; nothing where the version has no such sprite. */
    default void drawSprite(String sprite, int x, int y, int size) {}

    /** A mob effect icon next to the potion effect name in PotionHudElement. */
    default void drawPotionIcon(String effectId, int iconIndex, int x, int y, int size) {}

    /**
     * A resource pack's icon (its pack.png; the default pack's for a pack without one) as a size by size square. {@code pack} is a name
     * from {@link LadsGameBridge#getActiveResourcePacks}. Where the version cannot draw it, a plain square keeps the layout.
     */
    default void drawPackIcon(String pack, int x, int y, int size) { fill(x, y, x + size, y + size, 0xFF555555); }

    /**
     * HUD editor: this frame's game view (the world and the vanilla HUD, without the Lads HUD) scaled into the box.
     * False where no world is shown or the version cannot copy it; the editor then keeps its plain backdrop.
     */
    default boolean drawGameView(int x, int y, int width, int height) { return false; }

    /** Menu previews: the game view in the largest 16:9 box centred in this one, never squashed; that box {x, y, w, h}, or null. */
    default int[] drawGameView16x9(int x, int y, int width, int height) {
        int w = Math.min(width, height * 16 / 9), h = w * 9 / 16;
        int[] box = {x + (width - w) / 2, y + (height - h) / 2, w, h};
        return drawGameView(box[0], box[1], box[2], box[3]) ? box : null;
    }

    /**
     * A picture covering the box (cropped to its shape, centred): {@code source} is a jar resource ("/assets/...") or a file path,
     * read by {@link com.thelads.core.client.CrosshairBackground#read}. Each version keeps the last two pictures uploaded. False
     * where the version cannot draw pictures or this one cannot be read.
     */
    default boolean drawImage(String source, int x, int y, int width, int height) { return false; }
    /**
     * Cell number {@code cell} of a picture split into cols x rows equal cells, row by row (a GIF's frames, DmMedia), covering the
     * box like {@link #drawImage}. False where the version cannot draw pictures or this one cannot be read.
     */
    default boolean drawImageCell(String source, int cols, int rows, int cell, int x, int y, int width, int height) {
        return cols == 1 && rows == 1 && drawImage(source, x, y, width, height);
    }

    int getScaledWidth();

    int getScaledHeight();

    /** Pixels the hotbar is lifted above the screen bottom (Raised, Hovering Hotbar); hotbar-attached elements follow it. */
    default int hotbarLift() { return 0; }

    /** Vanilla's GUI scale factor (window pixels per GUI unit), or 0 where unknown (no separate Lads HUD scale then). */
    default int guiScale() { return 0; }

    /** The GUI scale as it really is: {@link #guiScale}, or a fraction such as 2.5 while GUI Scale (GuiScaleOverride) is on. */
    default double exactGuiScale() { return guiScale(); }

    /** One vanilla GUI unit in this graphics' units: 1, or the ratio of the two scales inside the Lads HUD's own scale (HudScale). */
    default double hudUnit() { return 1; }

    default LadsGameBridge getGame() {
        return LadsGameBridge.get();
    }
}
