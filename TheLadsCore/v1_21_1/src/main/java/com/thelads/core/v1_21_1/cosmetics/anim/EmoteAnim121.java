package com.thelads.core.v1_21_1.cosmetics.anim;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.thelads.core.client.cosmetics.Emotes;
import com.thelads.core.client.cosmetics.anim.Emote;
import com.thelads.core.client.cosmetics.anim.EmoteAnimator;
import com.thelads.core.client.cosmetics.anim.EmoteBody;
import com.thelads.core.client.cosmetics.anim.EmoteLibrary;
import net.fabricmc.loader.api.FabricLoader;
import com.thelads.core.client.cosmetics.anim.EmotePose;
import com.thelads.core.client.cosmetics.anim.EmoteKeys;
import com.thelads.core.client.cosmetics.anim.EmoteRules;
import com.thelads.core.config.ConfigManager;
import com.thelads.core.v1_21_1.feature.NativeKeyBindings121;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;

import static com.thelads.core.client.cosmetics.anim.Emote.*;

/**
 * Emotes on 1.21.1: the Emotes key and wheel, the local stop rules each tick, the pose on every rendered player (third person, the
 * inventory preview, armour copies it) and the dancing arms in first person. The network side fills Emotes for other players.
 */
public final class EmoteAnim121 {
    public static final KeyMapping KEY = new KeyMapping("key.theladscore.emotes", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, NativeKeyBindings121.CATEGORY);
    public static final Map<String, KeyMapping> EMOTE_KEYS = new LinkedHashMap<>();
    private static final float MODEL_SCALE = 0.9375f;
    /** PlayerRenderer.renderHand (the vanilla first-person arm) runs setupAnim too: no emote there. */
    public static boolean inHand;
    /** The local player is being drawn in first person while emoting (EmoteBodyMixin121): no head, moved back from the camera. */
    public static boolean body;
    private static final String VERSION = "1.21.1";
    private static PlayerModel<AbstractClientPlayer> wideArms, slimArms;
    private static boolean keysChecked;
    private static Entity lastEntity;
    private static EmotePose lastPose;
    private static BooleanSupplier fpmRenderingPlayer = () -> false;
    private static BooleanSupplier fpmBodyActive = () -> false;
    private static boolean askingFpm;

    private EmoteAnim121() {}

    public static void register() {
        KeyBindingHelper.registerKeyBinding(KEY);
        for (String id : EmoteLibrary.ids()) {
            KeyMapping binding = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                EmoteKeys.keyName(id),
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                EmoteKeys.CATEGORY
            ));
            EMOTE_KEYS.put(id, binding);
        }
        ClientTickEvents.END_CLIENT_TICK.register(EmoteAnim121::tick);
        if (FabricLoader.getInstance().isModLoaded("firstperson")) {
            EmoteBody.otherMod = EmoteBody.firstPersonModel();
            fpmRenderingPlayer = fpmRenderingPlayerSupplier();
            fpmBodyActive = fpmBodyActiveSupplier();
        }
        EmoteCapture121.register();
    }

    public static void play(String id) {
        LocalPlayer self = Minecraft.getInstance().player;
        if (self != null) Emotes.playLocal(self.getUUID(), id);
    }

    private static void tick(Minecraft mc) {
        if (!keysChecked) giveWay(mc);
        LocalPlayer self = mc.player;
        if (self == null) return;
        UUID id = self.getUUID();
        while (KEY.consumeClick()) {
            Emotes.Playing playing = Emotes.get(id);
            if (playing != null && !playing.stopping()) Emotes.stopLocal(id); // tap again: stop
            else if (mc.screen == null) mc.setScreen(new EmoteWheelScreen121());
        }
        for (Map.Entry<String, KeyMapping> e : EMOTE_KEYS.entrySet()) {
            while (e.getValue().consumeClick()) {
                if (mc.screen == null) EmoteKeys.pressed(id, e.getKey());
            }
        }
        if (Emotes.get(id) == null) return;
        Options o = mc.options;
        EmoteRules.Input in = EmoteRules.in;
        in.moving = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown();
        in.jumping = o.keyJump.isDown();
        in.sneaking = o.keyShift.isDown() || self.isShiftKeyDown();
        in.attacking = o.keyAttack.isDown();
        in.usingItem = o.keyUse.isDown() || self.isUsingItem();
        in.hurtTime = self.hurtTime;
        in.dead = self.isDeadOrDying() || mc.screen instanceof DeathScreen;
        in.busy = self.isPassenger() || self.isFallFlying() || self.isSwimming() || self.isSleeping() || self.getAbilities().flying;
        in.level = self.level();
        in.x = self.getX(); in.y = self.getY(); in.z = self.getZ();
        EmoteRules.tick(id);
        pose(self); // the blend-out finishes even while the player is not drawn
    }

    /** Once per install (first tick, all mods' keys loaded): Xaero's New Waypoint and ReplayMod's Player Overview give B to Emotes. */
    private static void giveWay(Minecraft mc) {
        keysChecked = true;
        if (ConfigManager.emoteKeyClashResolved(VERSION)) return;
        StringBuilder freed = new StringBuilder();
        if (KEY.isDefault())
            for (KeyMapping mapping : mc.options.keyMappings)
                // Only a key still at its own default: a player's own choice (Shift + B under Forge counts as B for same()) stays.
                if (mapping != KEY && EmoteKeys.GIVE_WAY.contains(mapping.getName()) && mapping.isDefault() && mapping.same(KEY)) {
                    mc.options.setKey(mapping, InputConstants.UNKNOWN);
                    freed.append(freed.length() == 0 ? "" : ", ").append(mapping.getName());
                }
        if (freed.length() > 0) {
            KeyMapping.resetMapping();
            mc.options.save();
            LoggerFactory.getLogger("TheLadsCore").info("Lads Emotes: B is the Emotes key; unbound {} (it was on B too), once", freed);
        }
        ConfigManager.markEmoteKeyClashResolved(VERSION);
    }

    /** A rendered player's emote pose this frame, or null (PlayerRenderer.scale, once per drawn player: one lookup when nobody emotes). */
    public static EmotePose pose(Entity entity) {
        lastPose = EmoteAnimator.pose(entity.getUUID(), entity != Minecraft.getInstance().player, entity.getX(), entity.getY(), entity.getZ());
        lastEntity = entity;
        return lastPose;
    }

    /** The same player's pose again within its draw (the model's setupAnim), without a second lookup. */
    public static EmotePose posed(Entity entity) { return entity == lastEntity ? lastPose : pose(entity); }

    /** Third person: the pose over the model vanilla (and the other mods) posed; the outer layer copies its parts again. */
    public static void apply(PlayerModel<?> model, EmotePose pose) {
        part(model.head, HEAD, pose);
        part(model.body, BODY, pose);
        part(model.rightArm, RIGHT_ARM, pose);
        part(model.leftArm, LEFT_ARM, pose);
        part(model.rightLeg, RIGHT_LEG, pose);
        part(model.leftLeg, LEFT_LEG, pose);
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }

    /** Fields vanilla's setupAnim never resets, back to rest before the next player is posed on this (shared) model. */
    public static void restore(PlayerModel<?> model) {
        model.head.zRot = 0; model.head.x = 0; model.head.z = 0;
        model.body.zRot = 0; model.body.x = 0; model.body.z = 0;
        model.rightLeg.x = -1.9f; model.leftLeg.x = 1.9f;
    }

    private static void part(ModelPart p, int part, EmotePose pose) {
        p.xRot = pose.rot(part, RX, p.xRot);
        p.yRot = pose.rot(part, RY, p.yRot);
        p.zRot = pose.rot(part, RZ, p.zRot);
        p.x = pose.pos(part, 0, p.x);
        p.y = pose.pos(part, 1, p.y);
        p.z = pose.pos(part, 2, p.z);
    }

    /** Local player is actively playing (or blending out of) a Lads Emote. */
    public static boolean isLocalEmoting() {
        LocalPlayer self = Minecraft.getInstance().player;
        return self != null && Emotes.get(self.getUUID()) != null;
    }

    /** True while First-Person Model is actively rendering the local player's third-person body (not disabled or suppressed by an ActivationHandler such as exposure:camera). */
    public static boolean isFpmBodyActive() {
        // FPM's own activation handler reads the held items, which comes back through our LogicHandler hooks: answer false
        // there (plain FPM behaviour), or the check recurses until the game hangs.
        if (askingFpm || Minecraft.getInstance().player == null) return false;
        askingFpm = true;
        try {
            return fpmBodyActive.getAsBoolean();
        } finally {
            askingFpm = false;
        }
    }

    /** True while the local player's own body is being drawn in first person (either by Lads Emotes or First-Person Model). */
    public static boolean isFirstPersonBodyRender() {
        return body || fpmRenderingPlayer.getAsBoolean();
    }

    private static BooleanSupplier fpmRenderingPlayerSupplier() {
        try {
            Method m = Class.forName("dev.tr7zw.firstperson.api.FirstPersonAPI").getMethod("isRenderingPlayer");
            return () -> {
                try {
                    return Boolean.TRUE.equals(m.invoke(null));
                } catch (ReflectiveOperationException e) {
                    return false;
                }
            };
        } catch (ReflectiveOperationException | LinkageError e) {
            return () -> false;
        }
    }

    private static BooleanSupplier fpmBodyActiveSupplier() {
        try {
            Class<?> coreClass = Class.forName("dev.tr7zw.firstperson.FirstPersonModelCore");
            Field instanceField = coreClass.getField("instance");
            Method getLogicHandler = coreClass.getMethod("getLogicHandler");
            Method shouldApply = Class.forName("dev.tr7zw.firstperson.LogicHandler").getMethod("shouldApplyThirdPerson", boolean.class);
            return () -> {
                try {
                    Object core = instanceField.get(null);
                    if (core == null) return false;
                    Object logic = getLogicHandler.invoke(core);
                    return logic != null && Boolean.TRUE.equals(shouldApply.invoke(logic, false));
                } catch (ReflectiveOperationException e) {
                    return false;
                }
            };
        } catch (ReflectiveOperationException | LinkageError e) {
            return () -> EmoteBody.otherMod.getAsBoolean();
        }
    }

    /** First person draws the local player's whole body, emote posed, instead of the floating arms (the option, EmoteBody). */
    public static boolean firstPersonBody() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        if (self == null || mc.getCameraEntity() != self || !mc.options.getCameraType().isFirstPerson()) return false;
        if (self.isSpectator() || self.isSleeping() || self.isPassenger() || self.isFallFlying() || self.isSwimming()) return false;
        return Emotes.get(self.getUUID()) != null && EmoteBody.shows(pose(self));
    }

    /** The normal first-person hand/item stays lowered while the local player's emote moves its arms. */
    public static boolean handsDown(LocalPlayer self) {
        Emotes.Playing playing = self == null ? null : Emotes.get(self.getUUID());
        if (playing == null || playing.stopping()) return false;
        Emote emote = EmoteLibrary.get(playing.id());
        return emote != null && (emote.rightArm || emote.leftArm);
    }

    /**
     * First person: the emote's arms where the body has them. The hand pose stack is the camera's; undoing the camera's pitch gives the
     * body's frame, then the model's axes and scale with the eyes at the origin, so ModelPart's own pivot and rotation put the arm where
     * third person has it. Drawn with an arm model of our own (the renderer's belongs to the vanilla hand).
     */
    public static void firstPersonArms(ItemInHandRenderer items, PoseStack pose, MultiBufferSource buffers, LocalPlayer self, int light, float partialTicks) {
        if (self == null || self.isInvisible()) return;
        EmotePose emote = pose(self);
        if (emote == null || !emote.firstPersonArms() || EmoteBody.otherMod.getAsBoolean()) return;
        boolean slim = "slim".equals(self.getSkin().model().id());
        PlayerModel<AbstractClientPlayer> model = slim ? (slimArms != null ? slimArms : (slimArms = arms(true)))
            : (wideArms != null ? wideArms : (wideArms = arms(false)));
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(self.getViewXRot(partialTicks)));
        pose.scale(-MODEL_SCALE, -MODEL_SCALE, MODEL_SCALE);
        pose.translate(0, self.getEyeHeight() / MODEL_SCALE - 1.501f, 0);
        ResourceLocation skin = self.getSkin().texture();
        boolean rightMain = self.getMainArm() == HumanoidArm.RIGHT;
        if (emote.emote.rightArm) {
            arm(model.rightArm, model.rightSleeve, self.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE), RIGHT_ARM, emote, pose, buffers, skin, light);
            heldItem(items, model, self, HumanoidArm.RIGHT, rightMain ? self.getMainHandItem() : self.getOffhandItem(), pose, buffers, light);
        }
        if (emote.emote.leftArm) {
            arm(model.leftArm, model.leftSleeve, self.isModelPartShown(PlayerModelPart.LEFT_SLEEVE), LEFT_ARM, emote, pose, buffers, skin, light);
            heldItem(items, model, self, HumanoidArm.LEFT, rightMain ? self.getOffhandItem() : self.getMainHandItem(), pose, buffers, light);
        }
        pose.popPose();
    }

    private static void arm(ModelPart arm, ModelPart sleeve, boolean sleeveShown, int part, EmotePose emote, PoseStack pose,
                            MultiBufferSource buffers, ResourceLocation skin, int light) {
        arm.setPos(emote.armPos(part, 0), emote.armPos(part, 1), emote.armPos(part, 2));
        arm.setRotation(emote.armRot(part, RX), emote.armRot(part, RY), emote.armRot(part, RZ));
        arm.visible = true;
        arm.render(pose, buffers.getBuffer(RenderType.entitySolid(skin)), light, OverlayTexture.NO_OVERLAY);
        if (!sleeveShown) return;
        sleeve.copyFrom(arm);
        sleeve.visible = true;
        sleeve.render(pose, buffers.getBuffer(RenderType.entityTranslucent(skin)), light, OverlayTexture.NO_OVERLAY);
    }

    /** The item in that hand, held as third person holds it (ItemInHandLayer's placement on the hand). */
    private static void heldItem(ItemInHandRenderer items, PlayerModel<?> model, LocalPlayer self, HumanoidArm arm, ItemStack stack, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        if (stack.isEmpty()) return;
        boolean left = arm == HumanoidArm.LEFT;
        pose.pushPose();
        model.translateToHand(arm, pose);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate((left ? -1 : 1) / 16f, 0.125f, -0.625f);
        items.renderItem(self, stack, left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, left, pose, buffers, light);
        pose.popPose();
    }

    private static PlayerModel<AbstractClientPlayer> arms(boolean slim) {
        return new PlayerModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim);
    }
}
