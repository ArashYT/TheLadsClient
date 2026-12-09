package com.thelads.core.v26_2.feature;

import com.thelads.core.client.KillBannerTimeline;
import com.thelads.core.client.killbanner.KillBannerPlayer;
import com.thelads.core.client.killbanner.KillBannerStrip;
import com.thelads.core.client.killbanner.KillBannerStyle;
import com.thelads.core.client.killbanner.KillBanners;
import com.thelads.core.client.killbanner.KillDetector;
import com.thelads.core.config.HudSettings;
import com.thelads.core.modules.ComboSoundsModule;
import com.thelads.core.modules.KillBannerModule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Kill banners the moment the client sees a kill (KillDetector): the death of a player, mob or boss the local player hit last,
 * or a plugin server's kill message. Hooks: KillBannerAttackMixin (attacks) and KillBannerPacketsMixin (damage and death
 * events, health, server chat), all on the client thread as the packet is handled. Kills queue their banners
 * (KillBannerTimeline); each client tick starts the next one whose turn has come. The streak ends on death (the death
 * screen, or a server's message that the player died), in a new world (dimension, Hypixel's next game) or on another server.
 */
public final class NativeKillBanner {
    private static final Identifier BASE = Identifier.fromNamespaceAndPath("theladscore", "textures/gui/base_kill_banner.png");
    private static final KillBannerTimeline BANNER = KillBanners.TIMELINE;
    private static ClientPacketListener trackedConnection;
    private static ClientLevel trackedLevel;
    private static int lastLabelDelta;
    private static boolean lastLabelPreview;
    private static String label = "";
    private NativeKillBanner() {}

    public static void tick() {
        KillBannerArt.sweep();
        if (NativeKillBannerPreview.tick()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!eligible()) {
            reset();
            if (ComboSoundsModule.bowActive()) KillBannerArrows.tick(minecraft); // Combo Sounds' bow sounds, Kill Banner off
            return;
        }
        if (trackedConnection != minecraft.getConnection() || trackedLevel != minecraft.level) {
            reset();
            trackedConnection = minecraft.getConnection();
            trackedLevel = minecraft.level;
        }
        if (!minecraft.player.isAlive()) {
            BANNER.clear();
            if (NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module) module.death();
        }
        KillBannerArrows.tick(minecraft);
        if (NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module) {
            play(module, KillBanners.poll(module, System.nanoTime()));
            KillBannerModule.Pick pick = module.chosen();
            if (pick.style() != null) KillBannerArt.warm(pick.style(), pick.variant());
        }
    }

    /** MultiPlayerGameMode.attack: where the crosshair's point lands on the target says whether it is a head hit (headHit). */
    public static void attacked(Entity target) {
        LivingEntity struck = victim(target);
        if (struck != null) ComboSoundsModule.onAttack(struck.getId(), struck instanceof Player); // Combo Sounds, with Kill Banner on or off
        if (!eligible()) return;
        boolean head = Minecraft.getInstance().hitResult instanceof EntityHitResult hit && hit.getType() == HitResult.Type.ENTITY
            && hit.getEntity() == target && headHit(target, Minecraft.getInstance().player.getEyePosition(), hit.getLocation());
        LivingEntity victim = victim(target);
        // A click on a body still falling over is no new hit: the death already counted.
        if (victim != null && !victim.isDeadOrDying()) KillBanners.DETECTOR.hitByMe(victim.getId(), names(victim), kind(victim), head, System.nanoTime());
    }

    /** Showcase director: a hit on {@code target} that is a head hit or not exactly as the take says (the crosshair would decide otherwise). */
    public static void showcaseHit(Entity target, boolean head) {
        LivingEntity victim = victim(target);
        if (eligible() && victim != null && !victim.isDeadOrDying()) KillBanners.DETECTOR.hitByMe(victim.getId(), names(victim), kind(victim), head, System.nanoTime());
    }

    /** One of the local player's arrows, coming from {@code from}, crossed {@code target}'s box at {@code at} (KillBannerArrows): a hit, in the head or not. */
    static void arrowHit(Entity target, Vec3 from, Vec3 at) {
        if (!eligible()) return;
        LivingEntity victim = victim(target);
        if (victim == null || victim.isDeadOrDying()) return;
        KillBanners.DETECTOR.hitByMe(victim.getId(), names(victim), kind(victim), headHit(target, from, at), System.nanoTime());
    }

    /** A hit from {@code from} through {@code at} on {@code target}: on the Ender Dragon, its "head" part; on anything else, the head about its eyes (KillDetector.headHit). */
    static boolean headHit(Entity target, Vec3 from, Vec3 at) {
        if (target instanceof EnderDragonPart part) return KillDetector.headPart(part.name);
        AABB box = target.getBoundingBox();
        float yaw = target instanceof LivingEntity living ? living.yBodyRot : target.getYRot();
        return KillDetector.headHit(from.x, from.y, from.z, at.x, at.y, at.z, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, target.getEyeY(), yaw);
    }

    /** A damage event: its cause (the attacker, or a projectile's owner) is the local player, someone else, or nobody. */
    public static void damaged(int entityId, int causeId) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) { // Combo Sounds: a combo hit, your hurt, or a bow hit (who, how far; never a hit the server says is someone else's)
            Entity hurt = minecraft.level == null ? null : minecraft.level.getEntity(entityId);
            boolean self = entityId == minecraft.player.getId();
            if (causeId >= 0 && causeId != minecraft.player.getId()) ComboSoundsModule.onHurt(entityId, self);
            else {
                if (hurt != null && !self && (eligible() || ComboSoundsModule.bowActive())) KillBannerArrows.reach(minecraft, hurt); // an arrow of yours, a tick behind
                ComboSoundsModule.onHurt(entityId, self, hurt instanceof Player, hurt == null ? 0 : minecraft.player.distanceTo(hurt));
            }
        }
        if (!eligible() || causeId < 0) return;
        if (causeId == minecraft.player.getId()) {
            if (victim(minecraft.level.getEntity(entityId)) instanceof LivingEntity victim)
                KillBanners.DETECTOR.damagedByMe(victim.getId(), names(victim), kind(victim), System.nanoTime());
        } else KillBanners.DETECTOR.hitByOther(entityId, System.nanoTime());
    }

    /**
     * The server's arrow-hit-player event (KillBannerPacketsMixin): your arrows are looked at once more first (the one landing may
     * not have crossed its victim on the client yet), then Combo Sounds hears it.
     */
    public static void arrowHitPlayer() {
        if (!ComboSoundsModule.bowActive()) return;
        KillBannerArrows.tick(Minecraft.getInstance());
        ComboSoundsModule.onArrowHitPlayer();
    }

    /** A death event, or a health update to zero. */
    public static void died(Entity entity) {
        if (entity != null && eligible()) kill(KillBanners.DETECTOR.died(entity.getId(), System.nanoTime()));
    }

    /**
     * A server (system) chat line, not the action bar: a kill, or the player's own death (it ends the streak). A vanilla death
     * message is read by its translation key and names, so it counts in any client language.
     */
    public static void chat(Component message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (message == null || !eligible()) return;
        Set<String> me = names(minecraft.player);
        String text = null;
        if (message.getContents() instanceof TranslatableContents death) {
            List<String> args = new ArrayList<>();
            for (Object arg : death.getArgs()) args.add(arg instanceof Component part ? part.getString() : String.valueOf(arg));
            text = KillDetector.deathLine(death.getKey(), args);
        }
        if (text == null) text = message.getString();
        if (KillDetector.myDeath(text, me)) {
            BANNER.endStreak();
            if (NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module) module.death();
            return;
        } // the player's own death is never also a kill
        kill(KillBanners.DETECTOR.chat(text, me, NativeKillBanner::players, System.nanoTime()));
    }

    /**
     * The other players in the world, and in the tab list those the world does not hold: a kill message may name one the client
     * saw no hit on (a knock into the void, a player already gone).
     */
    private static Map<Integer, Set<String>> players() {
        Minecraft mc = Minecraft.getInstance();
        Map<Integer, Set<String>> players = new HashMap<>();
        for (Player player : mc.level.players())
            if (player != mc.player) players.put(player.getId(), names(player));
        for (var info : mc.getConnection().getOnlinePlayers()) {
            java.util.UUID id = info.getProfile().id();
            if (id == null || id.equals(mc.player.getUUID()) || mc.level.getPlayerByUUID(id) != null) continue;
            players.put(KillDetector.tabId(id), KillDetector.names(info.getProfile().name(),
                info.getTabListDisplayName() != null ? info.getTabListDisplayName().getString() : null));
        }
        return players;
    }

    private static void kill(KillDetector.Kill kill) {
        if (kill == null || !(NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module)) return;
        play(module, KillBanners.fire(module, kill, System.nanoTime()));
    }

    /** The living entity a hit lands on: the Ender Dragon for its parts. */
    private static LivingEntity victim(Entity entity) {
        if (entity instanceof EnderDragonPart part) return part.parentMob;
        return entity instanceof LivingEntity living && !(living instanceof ArmorStand) && living != Minecraft.getInstance().player ? living : null;
    }

    private static KillDetector.Kind kind(LivingEntity entity) {
        if (entity instanceof Player) return KillDetector.Kind.PLAYER;
        return entity instanceof EnderDragon || entity instanceof WitherBoss || entity instanceof Warden || entity instanceof ElderGuardian
            ? KillDetector.Kind.BOSS : KillDetector.Kind.MOB;
    }

    /** A player's account name and the names the tab list gives them (the local player's /nick on Hypixel is only there). */
    private static Set<String> names(LivingEntity entity) {
        if (!(entity instanceof Player player)) return Set.of();
        var info = Minecraft.getInstance().getConnection().getPlayerInfo(player.getUUID());
        Set<String> names = KillDetector.names(player.getGameProfile().name(),
            info != null && info.getTabListDisplayName() != null ? info.getTabListDisplayName().getString() : player.getDisplayName().getString());
        if (info != null && info.getProfile().name() != null && !info.getProfile().name().isEmpty()) names.add(info.getProfile().name());
        return names;
    }

    private static boolean eligible() {
        Minecraft minecraft = Minecraft.getInstance();
        return NativeQualityOfLife.enabled("KillBanner") && minecraft.level != null && minecraft.player != null
            && minecraft.getConnection() != null && minecraft.getConnection().getConnection().isConnected();
    }

    /** QA: binds the current connection now, so the next tick does not reset a banner fired on purpose. */
    static void bindCurrent() {
        if (!eligible()) return;
        trackedConnection = Minecraft.getInstance().getConnection();
        trackedLevel = Minecraft.getInstance().level;
    }

    public static void reset() {
        trackedConnection = null;
        trackedLevel = null;
        KillBanners.reset();
    }

    /** A preview or QA banner: {@code style} 0 Base, 1 Reaver, 2 Rogue, with the module's variant for that skin. */
    static void trigger(int kills, boolean preview) {
        trigger(kills, preview, false);
    }

    static void trigger(int kills, boolean preview, boolean headshot) {
        if (NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module) trigger(kills, preview, headshot, module.chosen());
    }

    /** QA: a banner of this pick (a random skin's, say), with its sound. */
    static void trigger(int kills, boolean preview, boolean headshot, KillBannerModule.Pick pick) {
        if (!eligible() || !(NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module)) return;
        play(module, KillBanners.show(module, kills, preview, headshot, pick, System.nanoTime()));
    }

    private static void play(KillBannerModule module, String sound) {
        if (sound == null) return;
        SoundEvent event = sound.isEmpty() ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvent.createVariableRangeEvent(Identifier.parse(sound));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(event), 1, KillBanners.volume(sound, module.volume.getValue())));
    }

    /** Kill Banner picker art (LadsGraphics.drawKillBanner). */
    public static boolean drawThumb(GuiGraphicsExtractor g, String skin, int variant, int x, int y, int w, int h) {
        try {
            KillBannerStyle style = KillBannerStyle.fromId(skin);
            KillBannerArt.thumb(g, style, variant, x, y, w, h);
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /** The Kill Banner settings preview: the skin's banners for 1 to 5 kills in turn, {@code clock} seconds into the loop. */
    public static boolean drawPreview(GuiGraphicsExtractor g, String skin, int variant, int x, int y, int w, int h, double clock) {
        try {
            KillBannerArt.preview(g, KillBannerStyle.fromId(skin), variant, x, y, w, h, clock);
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /** Kill Banner picker: a skin's one-kill sound. */
    public static void previewSound(String skin, float volume) {
        KillBannerStyle style = KillBannerStyle.fromId(skin);
        SoundEvent event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("theladscore", style.id + "_kill_1"));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(event), 1, volume));
    }

    static KillBannerTimeline timeline() { return BANNER; }

    public static void render(GuiGraphicsExtractor graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!eligible() || minecraft.gui.hud.isHidden()
            || !(NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module)) return;
        double age = BANNER.age(System.nanoTime());
        if (age < 0) return;
        KillBannerModule.Pick pick = KillBanners.shown(module);
        KillBannerStyle style = pick.style();
        float size = (float) module.size.getValue() / 100f;
        // Above an action bar that showed over it as it started, for its whole animation (KillBanners.lift).
        graphics.pose().pushMatrix();
        graphics.pose().translate(0, -KillBanners.lift(new com.thelads.core.v26_2.adapter.GuiGraphicsExtractorLadsAdapter(graphics), style, size));
        try {
            if (style == null) {
                renderBase(graphics, minecraft, module, age);
                return;
            }
            // As the game: the kill mark and its flicker belong to a headshot; the HEADSHOT label is the client's option on top.
            boolean headshot = BANNER.headshot(), mark = headshot && module.killMark.get(), label = module.headshotBanner.get();
            if (style.isAnimated()) {
                KillBannerStrip strip = style.strip(BANNER.sequence());
                KillBannerPlayer.Frame frame = KillBannerPlayer.at(style, strip, age, module.duration.getValue(), headshot, BANNER.cutAge());
                if (frame != null) KillBannerArt.draw(graphics, style, pick.variant(), BANNER.sequence(), strip, frame, size, mark, label);
            } else {
                KillBannerPlayer.Layers layers = KillBannerPlayer.layers(style, BANNER.sequence(), age, module.duration.getValue(), headshot, BANNER.cutAge());
                if (layers != null) KillBannerArt.draw(graphics, style, pick.variant(), BANNER.sequence(), layers, size, mark, label);
            }
        } finally {
            graphics.pose().popMatrix();
        }
    }

    private static void renderBase(GuiGraphicsExtractor graphics, Minecraft minecraft, KillBannerModule module, double age) {
        double opacity = KillBannerTimeline.opacity(age, module.duration.getValue());
        if (opacity <= 0) return;
        if (lastLabelDelta != BANNER.sequence() || lastLabelPreview != BANNER.preview() || label.isEmpty()) {
            lastLabelDelta = BANNER.sequence();
            lastLabelPreview = BANNER.preview();
            label = BANNER.preview() ? "PREVIEW" : BANNER.sequence() == 1 ? "KILL" : BANNER.sequence() + " KILLS";
        }
        var image = minecraft.getTextureManager().getTexture(BASE).textureView().texture();
        int sourceWidth = image.getWidth(0), sourceHeight = image.getHeight(0);
        if (sourceWidth <= 0 || sourceHeight <= 0) return;
        int height = Math.round(74 * (float) module.size.getValue() / 100f), width = Math.round(height * (float) sourceWidth / sourceHeight);
        float entrance = (float) (1 - Math.pow(1 - Math.min(1, age / .22), 3));
        float scale = .85f + .15f * entrance;
        int alpha = (int) Math.round(255 * opacity);
        int chosenColor = module.textColor.isUseGlobal() ? HudSettings.getInstance().getGlobalColor() : module.textColor.getColor();
        int textAlpha = (int) Math.round(((chosenColor >>> 24) & 255) * opacity);
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(graphics.guiWidth() / 2f, Math.max(12, graphics.guiHeight() - 80 - height) + (1 - entrance) * 8);
            graphics.pose().scale(scale, scale);
            graphics.blit(GuiPipeline.TEXTURED, BASE, -width / 2, 0, 0, 0,
                width, height, sourceWidth, sourceHeight, sourceWidth, sourceHeight, alpha << 24 | 0xffffff);
            graphics.text(minecraft.font, label, -minecraft.font.width(label) / 2, height + 3,
                textAlpha << 24 | chosenColor & 0xffffff, true);
        } finally {
            graphics.pose().popMatrix();
        }
    }
}
