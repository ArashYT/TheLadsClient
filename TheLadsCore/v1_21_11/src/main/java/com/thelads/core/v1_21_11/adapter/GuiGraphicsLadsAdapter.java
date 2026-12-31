package com.thelads.core.v1_21_11.adapter;

import com.thelads.core.client.bridge.IconAtlas;
import com.thelads.core.client.bridge.LadsGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.RenderPipelines;

public class GuiGraphicsLadsAdapter implements LadsGraphics {
    private final GuiGraphics guiGraphics;
    private final Font font;
    private static volatile Object metricsEpoch = new Object();
    private static Font metricsFont;
    /** FontMetricsMixin: a font or resource-pack reload changes text widths. */
    public static void invalidateMetrics() { metricsEpoch = new Object(); }
    @Override public Object textMetricsKey() {
        if (metricsFont != font) { metricsFont = font; invalidateMetrics(); }
        return metricsEpoch;
    }

    public GuiGraphicsLadsAdapter(GuiGraphics guiGraphics, Font font) {
        this.guiGraphics = guiGraphics;
        this.font = (font != null) ? font : Minecraft.getInstance().font;
    }

    public GuiGraphicsLadsAdapter(GuiGraphics guiGraphics) {
        this(guiGraphics, Minecraft.getInstance().font);
    }

    public GuiGraphics getVanilla() {
        return guiGraphics;
    }

    @Override public boolean drawKillBanner(String skin, int variant, int x, int y, int width, int height) {
        return com.thelads.core.v1_21_11.feature.NativeKillBanner.drawThumb(guiGraphics, skin, variant, x, y, width, height);
    }
    @Override public boolean drawImage(String source, int x, int y, int width, int height) {
        return com.thelads.core.v1_21_11.gui.CrosshairBackdrop12111.draw(guiGraphics, source, x, y, width, height);
    }
    @Override public boolean drawImageCell(String source, int cols, int rows, int cell, int x, int y, int width, int height) {
        return com.thelads.core.v1_21_11.gui.CrosshairBackdrop12111.drawCell(guiGraphics, source, cols, rows, cell, x, y, width, height);
    }
    @Override public void drawModIcon(String id, int x, int y, int size) {
        if (!com.thelads.core.v1_21_11.gui.ModIcons.draw(guiGraphics, id, x, y, size)) LadsGraphics.super.drawModIcon(id, x, y, size);
    }

    @Override public void drawBossBars(int x, int y, int max, boolean names, boolean preview) {
        var overlay = (com.thelads.core.v1_21_11.mixin.hud.BossBarAccessor) Minecraft.getInstance().gui.getBossOverlay();
        var events = new java.util.ArrayList<net.minecraft.world.BossEvent>(overlay.ladsEvents().values());
        if (events.isEmpty() && preview) events.add(new net.minecraft.client.gui.components.LerpingBossEvent(java.util.UUID.randomUUID(),
            net.minecraft.network.chat.Component.literal("Boss bar preview"), .65f, net.minecraft.world.BossEvent.BossBarColor.PURPLE,
            net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS, false, false, false));
        int row = 0;
        for (var event : events) {
            if (row >= max) break;
            int yy = y + row++ * 19;
            overlay.ladsDrawBar(guiGraphics, x, yy + 10, event);
            if (names) guiGraphics.drawString(font, event.getName(), x + (182 - font.width(event.getName())) / 2, yy, 0xFFFFFFFF);
        }
    }

    @Override public void drawItemIcon(String itemKey, int x, int y) {
        if (itemKey == null) return;
        Identifier id = Identifier.tryParse(itemKey.indexOf(':') > 0 ? itemKey : "minecraft:" + itemKey);
        var item = id == null ? java.util.Optional.<net.minecraft.world.item.Item>empty() : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id);
        guiGraphics.renderItem(new net.minecraft.world.item.ItemStack(item.orElse(net.minecraft.world.item.Items.COMPASS)), x, y);
    }

    @Override public boolean drawKillBannerPreview(String skin, int variant, int x, int y, int width, int height, double clock) {
        return com.thelads.core.v1_21_11.feature.NativeKillBanner.drawPreview(guiGraphics, skin, variant, x, y, width, height, clock);
    }
    @Override public boolean drawCrosshairPreview(int cx, int cy) {
        return com.thelads.core.v1_21_11.feature.crosshair.NativeCrosshair.preview(guiGraphics, cx, cy);
    }

    @Override public int actionBarWidth(Object text) {
        return text instanceof net.minecraft.network.chat.Component message ? font.width(message) : LadsGraphics.super.actionBarWidth(text);
    }

    @Override public void drawActionBar(Object text, int x, int y, int color, boolean shadow, boolean plain) {
        if (!(text instanceof net.minecraft.network.chat.Component message)) { LadsGraphics.super.drawActionBar(text, x, y, color, shadow, plain); return; }
        if (!plain) { guiGraphics.drawString(font, message, x, y, color, shadow); return; }
        // Its own colours left out (formatting codes in its text included, as the font reads them): the rest of its style stays.
        net.minecraft.util.FormattedCharSequence styled = message.getVisualOrderText();
        guiGraphics.drawString(font, (net.minecraft.util.FormattedCharSequence) sink -> styled.accept((i, style, c) -> sink.accept(i, style.withColor((net.minecraft.network.chat.TextColor) null), c)), x, y, color, shadow);
    }

    private static final Identifier HOTBAR = Identifier.withDefaultNamespace("hud/hotbar");
    private static final Identifier[] EMPTY_ARMOR = {Identifier.withDefaultNamespace("container/slot/helmet"),
        Identifier.withDefaultNamespace("container/slot/chestplate"), Identifier.withDefaultNamespace("container/slot/leggings"),
        Identifier.withDefaultNamespace("container/slot/boots")};
    private static final java.util.concurrent.ConcurrentHashMap<String, Identifier> IDENTIFIER_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Identifier> MOB_EFFECT_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    @Override public void drawGuiIcon(String sprite, int u, int v, int x, int y, int width, int height) {
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, IDENTIFIER_CACHE.computeIfAbsent(sprite, Identifier::parse), x, y, width, height);
    }

    @Override public void drawSprite(String sprite, int x, int y, int size) {
        if (sprite == null) return;
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, IDENTIFIER_CACHE.computeIfAbsent(sprite, Identifier::parse), x, y, size, size);
    }

    @Override public void drawPotionIcon(String effectId, int iconIndex, int x, int y, int size) {
        if (effectId != null && !effectId.isEmpty()) {
            try {
                Identifier id = MOB_EFFECT_CACHE.computeIfAbsent(effectId, k -> Identifier.withDefaultNamespace("mob_effect/" + k));
                guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, id, x, y, size, size);
            } catch (Throwable ignored) {}
        }
    }

    @Override public void drawPackIcon(String pack, int x, int y, int size) { com.thelads.core.v1_21_11.gui.PackIcons.draw(guiGraphics, pack, x, y, size); }

    @Override public void drawHotbarSlots(int x, int y, int slots) {
        if (slots == 4) {
            guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, 182, 22, 0, 0, x, y, 41, 22);
            guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, 182, 22, 141, 0, x + 41, y, 41, 22);
            return;
        }
        int width = 1 + slots * 20;
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, 182, 22, 0, 0, x, y, width, 22);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, 182, 22, 181, 0, x + width, y, 1, 22);
    }

    @Override public void drawArmorSlot(int slot, int x, int y, boolean preview) {
        var equipment = new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.HEAD,
            net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET};
        var player = Minecraft.getInstance().player;
        net.minecraft.world.item.ItemStack stack = net.minecraft.world.item.ItemStack.EMPTY;
        if (preview) {
            // The editor sample: a worn helmet, no chestplate, leggings and boots.
            var items = new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.TURTLE_HELMET, null,
                net.minecraft.world.item.Items.IRON_LEGGINGS, net.minecraft.world.item.Items.GOLDEN_BOOTS};
            if (items[slot] != null) {
                stack = new net.minecraft.world.item.ItemStack(items[slot]);
                if (slot != 2) stack.setDamageValue(stack.getMaxDamage() * (slot == 0 ? 9 : 2) / 10);
            }
        } else if (player != null) stack = player.getItemBySlot(equipment[slot]);
        if (stack.isEmpty()) guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, EMPTY_ARMOR[slot], x, y, 16, 16, 0.35f);
        else { guiGraphics.renderItem(stack, x, y); guiGraphics.renderItemDecorations(font, stack, x, y); }
    }

    @Override public void drawInventorySlot(int slot, int x, int y, boolean preview) {
        var player = Minecraft.getInstance().player;
        net.minecraft.world.item.ItemStack stack = net.minecraft.world.item.ItemStack.EMPTY;
        if (preview) {
            if (slot == 0) stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
            else if (slot == 1) stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE, 16);
            else if (slot == 2) stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENDER_PEARL, 8);
            else if (slot == 3) stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
            else if (slot == 4) stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64);
            else if (slot == 5) stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WATER_BUCKET);
            else if (slot == 6) stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW);
            else if (slot == 7) stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW, 32);
        } else if (player != null) {
            int idx = slot + 9;
            if (idx >= 0 && idx < player.getInventory().getContainerSize()) stack = player.getInventory().getItem(idx);
        }
        if (!stack.isEmpty()) { guiGraphics.renderItem(stack, x, y); guiGraphics.renderItemDecorations(font, stack, x, y); }
    }

    @Override public void drawPlayerModel(int x, int y, int width, int height, boolean editor) {
        com.thelads.core.v1_21_11.feature.paperdoll.PaperDoll12111.render(guiGraphics, x, y, width, height, editor);
    }

    @Override public int guiScale() { return Minecraft.getInstance().getWindow().getGuiScale(); }

    @Override public void drawArmorItem(int index, int x, int y, boolean preview) {
        var stack = armorStack(index, preview);
        if (!stack.isEmpty()) { guiGraphics.renderItem(stack, x, y); guiGraphics.renderItemDecorations(font, stack, x, y); }
    }

    /** The index-th equipped armor piece (feet first, as the bridge lists them), or a damaged diamond sample for previews. */
    static net.minecraft.world.item.ItemStack armorStack(int index, boolean preview) {
        if (preview) {
            var stack = new net.minecraft.world.item.ItemStack(index == 0 ? net.minecraft.world.item.Items.DIAMOND_HELMET : net.minecraft.world.item.Items.DIAMOND_CHESTPLATE);
            stack.setDamageValue(stack.getMaxDamage() / 4);
            return stack;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) return net.minecraft.world.item.ItemStack.EMPTY;
        int visible = 0;
        for (var slot : new net.minecraft.world.entity.EquipmentSlot[] {net.minecraft.world.entity.EquipmentSlot.FEET, net.minecraft.world.entity.EquipmentSlot.LEGS,
            net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.HEAD}) {
            var candidate = player.getItemBySlot(slot);
            if (!candidate.isEmpty() && visible++ == index) return candidate;
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }

    @Override
    public void fill(int minX, int minY, int maxX, int maxY, int color) {
        guiGraphics.fill(minX, minY, maxX, maxY, color);
    }

    @Override
    public void drawText(String text, int x, int y, int color, boolean shadow) {
        if (text != null && font != null) {
            guiGraphics.drawString(font, text, x, y, color, shadow);
        }
    }

    @Override
    public void drawCenteredText(String text, int centerX, int y, int color, boolean shadow) {
        if (text != null && font != null) {
            // drawCenteredString always draws a shadow; the HUD's Shadow OFF must reach centered text too.
            guiGraphics.drawString(font, text, centerX - font.width(text) / 2, y, color, shadow);
        }
    }

    @Override
    public int textWidth(String text) {
        return (text != null && font != null) ? font.width(text) : 0;
    }

    @Override
    public int fontHeight() {
        return (font != null) ? font.lineHeight : 9;
    }

    @Override
    public void pushPose() {
        guiGraphics.pose().pushMatrix();
    }

    @Override
    public void popPose() {
        guiGraphics.pose().popMatrix();
    }

    @Override
    public void translate(float x, float y) {
        guiGraphics.pose().translate(x, y);
    }

    @Override
    public void rotate(float degrees) {
        guiGraphics.pose().rotate((float)Math.toRadians(degrees));
    }

    @Override
    public void scale(float sx, float sy) {
        guiGraphics.pose().scale(sx, sy);
    }

    @Override
    public void enableScissor(int minX, int minY, int maxX, int maxY) {
        guiGraphics.enableScissor(minX, minY, maxX, maxY);
    }

    @Override
    public void disableScissor() {
        guiGraphics.disableScissor();
    }

    @Override
    public void blit(String texture, int x, int y, int u, int v, int width, int height) {
        Identifier loc = Identifier.tryParse(texture != null ? texture : "minecraft:textures/gui/icons.png");
        if (loc != null) {
            var gpuTexture = Minecraft.getInstance().getTextureManager().getTexture(loc).getTexture();
            guiGraphics.blit(RenderPipelines.GUI_TEXTURED, loc, x, y, u, v, width, height,
                gpuTexture.getWidth(0), gpuTexture.getHeight(0));
        }
    }

    private static final com.thelads.core.client.auth.SkinProfiles<com.mojang.authlib.GameProfile> SKIN_PROFILES = new com.thelads.core.client.auth.SkinProfiles<>(id -> {
        var result = Minecraft.getInstance().services().sessionService().fetchProfile(id, false);
        return result == null ? null : result.profile();
    });

    private static final Identifier ICONS = Identifier.fromNamespaceAndPath(IconAtlas.NAMESPACE, IconAtlas.PATH);

    /** A glyph of the Flaticon atlas, its white tinted by {@code color}: the cell's square scaled to size by size (linear filter: lads_icons.png.mcmeta). */
    @Override
    public boolean drawIcon(int cell, int x, int y, int size, int color) {
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, ICONS, x, y, IconAtlas.u(cell), IconAtlas.v(cell), size, size, IconAtlas.CELL, IconAtlas.CELL,
            IconAtlas.SIZE, IconAtlas.SIZE, color);
        return true;
    }

    private static final java.util.Map<java.util.UUID, PlayerSkin> LAST_SKIN = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void drawHead(String username, String uuid, int x, int y, int size) {
        try {
            Minecraft mc = Minecraft.getInstance();
            uuid = com.thelads.core.client.auth.SkinProfiles.orSession(username, uuid, mc.getUser().getName(), mc.getUser().getProfileId());
            java.util.UUID parsedUuid = null;
            if (uuid != null && !uuid.isBlank()) {
                String clean = uuid.replace("-", "").trim();
                if (clean.length() == 32) {
                    try {
                        parsedUuid = java.util.UUID.fromString(clean.replaceFirst("(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}+)", "$1-$2-$3-$4-$5"));
                    } catch (Exception ignored) {}
                } else {
                    try {
                        parsedUuid = java.util.UUID.fromString(uuid.trim());
                    } catch (Exception ignored) {}
                }
            }
            if (parsedUuid == null) {
                parsedUuid = java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + (username != null ? username : "Player")).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(parsedUuid, username != null ? username : "Player");
            com.mojang.authlib.GameProfile real = SKIN_PROFILES.get(parsedUuid);
            com.mojang.authlib.GameProfile shown = real != null ? real : profile;
            java.util.function.Supplier<PlayerSkin> lookup = mc.getSkinManager().createLookup(shown, false);
            PlayerSkin skin = lookup != null ? lookup.get() : null;
            PlayerSkin fallback = net.minecraft.client.resources.DefaultPlayerSkin.get(profile);
            if (skin == null || skin.equals(net.minecraft.client.resources.DefaultPlayerSkin.get(shown))) {
                // Vanilla answers with the default skin (Alex for many ids) while its skin cache reloads: keep the last real one on screen
                PlayerSkin kept = LAST_SKIN.get(shown.id());
                skin = kept != null ? kept : fallback;
            } else {
                if (LAST_SKIN.size() > 256) LAST_SKIN.clear();
                LAST_SKIN.put(shown.id(), skin);
            }
            if (skin != null) {
                PlayerFaceRenderer.draw(guiGraphics, skin, x, y, size);
                return;
            }
        } catch (Exception ignored) {}
        try {
            com.mojang.authlib.GameProfile fallback = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Player");
            PlayerSkin skin = net.minecraft.client.resources.DefaultPlayerSkin.get(fallback);
            if (skin != null) {
                PlayerFaceRenderer.draw(guiGraphics, skin, x, y, size);
                return;
            }
        } catch (Exception ignored) {}
    }

    @Override
    public int getScaledWidth() {
        return guiGraphics.guiWidth();
    }

    @Override
    public int getScaledHeight() {
        return guiGraphics.guiHeight();
    }

    @Override
    public int hotbarLift() {
        return com.thelads.core.v1_21_11.embedded.hoveringhotbar.HoveringHotbar.hotbarLift();
    }
}
