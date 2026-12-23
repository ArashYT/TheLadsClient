package com.thelads.core.v1_21_11.feature;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.config.Option;
import com.thelads.core.modules.OldAnimationsModule;
import com.thelads.core.modules.OldAnimationsModule.Feature;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thelads.core.v1_21_11.feature.qa.mixin.OldAnimationsQaInvoker;
import com.thelads.core.v1_21_11.feature.qa.mixin.ScreenEffectQaInvoker;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.slf4j.LoggerFactory;

/**
 * Opt-in QA for 1.7 Animations: drives each hooked game method with the module off, then on, and requires the hook to have run
 * and changed what the game produced (recorded submissions, flags and values). Held items, use, pose and fire are set on this
 * client only and restored; nothing is sent to the server.
 */
final class NativeOldAnimationsProbe {
    private static final int LIGHT = 0xF000F0;
    private static int passed;
    private NativeOldAnimationsProbe() {}

    /** One recorded submission: the collector method, its display context (items), colour (models) and matrix. */
    private record Call(String method, ItemDisplayContext context, int tint, Matrix4f pose) {}

    static int run() throws ReflectiveOperationException {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        OldAnimationsModule module = NativeOldAnimations.module();
        Module legacy = NativeQualityOfLife.module("LegacySwing");
        Module itemPhysics = NativeQualityOfLife.module(com.thelads.core.modules.ItemPhysicsModule.NAME);
        boolean enabledBefore = module.isEnabled(), legacyBefore = legacy.isEnabled(),
            itemPhysicsBefore = itemPhysics != null && itemPhysics.isEnabled();
        long modifiedBefore = module.getLastModified(), legacyModified = legacy.getLastModified(),
            itemPhysicsModified = itemPhysics != null ? itemPhysics.getLastModified() : 0L;
        Map<Option, JsonElement> options = new LinkedHashMap<>();
        for (Option option : module.getOptions()) options.put(option, option.save().deepCopy());
        Map<EquipmentSlot, ItemStack> worn = new LinkedHashMap<>();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.CHEST})
            worn.put(slot, player.getItemBySlot(slot));
        ItemInHandRenderer hands = shownHands();
        ItemStack mainShown = hands.mainHandItem, offShown = hands.offHandItem;
        float mainHeight = hands.mainHandHeight, mainHeightOld = hands.oMainHandHeight,
            offHeight = hands.offHandHeight, offHeightOld = hands.oOffHandHeight;
        Camera camera = mc.gameRenderer.getMainCamera();
        float eye = camera.eyeHeight, eyeOld = camera.eyeHeightOld;
        Gui hud = mc.gui;
        long blinkTime = hud.healthBlinkTime;
        // renderPlayerHealth writes these too: lastHealth, displayHealth, lastHealthTime.
        var lastHealthField = MemberQa12111.field(Gui.class, "field_2014", "I");
        var displayHealthField = MemberQa12111.field(Gui.class, "field_2033", "I");
        var healthTimeField = MemberQa12111.field(Gui.class, "field_2012", "J");
        Object lastHealth = lastHealthField.get(hud), displayHealth = displayHealthField.get(hud), healthTime = healthTimeField.get(hud);
        Pose poseBefore = player.getPose();
        int strength = player.attackStrengthTicker, swap = player.itemSwapTicker;
        passed = 0;
        try {
            require(ModuleSupport.isBuiltIn(OldAnimationsModule.NAME), "1.7 Animations is built in on this version");
            legacy.setEnabled(false); // the pure 1.7 swing, not Legacy Console's
            if (itemPhysics != null) itemPhysics.setEnabled(false); // 2D dropped items yield when Item Physics is on
            module.getOptions().forEach(Option::reset); // every option on
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD), shield = new ItemStack(Items.SHIELD), beef = new ItemStack(Items.COOKED_BEEF);

            // First person: the item draw with the module off is vanilla's; on, the 1.7 placement draws with no display transform.
            List<Call> off = hands(false, new ItemStack(Items.BOW), ItemStack.EMPTY, InteractionHand.MAIN_HAND, 20, 0);
            changed(Feature.BOW, off, hands(true, new ItemStack(Items.BOW), ItemStack.EMPTY, InteractionHand.MAIN_HAND, 20, 0));
            off = hands(false, beef, ItemStack.EMPTY, InteractionHand.MAIN_HAND, 10, 0);
            changed(Feature.EAT_DRINK, off, hands(true, beef, ItemStack.EMPTY, InteractionHand.MAIN_HAND, 10, 0));
            List<Call> eaten = hands(true, beef, ItemStack.EMPTY, InteractionHand.MAIN_HAND, 10, 0);
            require(!moved(eaten, hands(true, beef, ItemStack.EMPTY, InteractionHand.MAIN_HAND, 10, 0.5f))
                && !NativeOldAnimations.APPLIED.contains(Feature.SWING_WHILE_USING), "eating while clicking shows only the eating pose, no swing");
            ItemStack bow = new ItemStack(Items.BOW);
            List<Call> swung = hands(true, bow, ItemStack.EMPTY, InteractionHand.MAIN_HAND, 10, 0.5f);
            require(NativeOldAnimations.APPLIED.contains(Feature.SWING_WHILE_USING), "Swing while using items: the swing shows while drawing a bow");
            module.option(Feature.SWING_WHILE_USING).set(false);
            require(moved(swung, hands(true, bow, ItemStack.EMPTY, InteractionHand.MAIN_HAND, 10, 0.5f))
                && !NativeOldAnimations.APPLIED.contains(Feature.SWING_WHILE_USING), "Swing while using items: off hides the swing (1.8)");
            module.option(Feature.SWING_WHILE_USING).set(true);
            off = hands(false, new ItemStack(Items.FISHING_ROD), ItemStack.EMPTY, null, 0, 0);
            changed(Feature.ROD, off, hands(true, new ItemStack(Items.FISHING_ROD), ItemStack.EMPTY, null, 0, 0));
            off = hands(false, sword, ItemStack.EMPTY, null, 0, 0);
            changed(Feature.HELD_ITEMS, off, hands(true, sword, ItemStack.EMPTY, null, 0, 0)); // the idle sword sits where 1.7 held it
            require(!icon(hands(true, new ItemStack(Items.STONE), ItemStack.EMPTY, null, 0, 0))
                && !icon(hands(true, ItemStack.EMPTY, shield, null, 0, 0)), "held blocks and shields keep vanilla's 3D placement");
            ItemStack torch = new ItemStack(Items.TORCH);
            require(icon(hands(true, torch, ItemStack.EMPTY, null, 0, 0)), "Legacy Swing off: the torch is held where 1.7 held it");
            legacy.setEnabled(true);
            require(!icon(hands(true, torch, ItemStack.EMPTY, null, 0, 0)) && icon(hands(true, sword, ItemStack.EMPTY, null, 0, 0)),
                "Legacy Swing on: a block item keeps vanilla's placement, so Legacy Swing alone animates placing it; the sword stays 1.7's");
            legacy.setEnabled(false);

            // The modern sword block: a sword while the off hand blocks with a shield; the shield hides and the sword blocks.
            off = hands(false, sword, shield, InteractionHand.OFF_HAND, 5, 0);
            List<Call> block = hands(true, sword, shield, InteractionHand.OFF_HAND, 5, 0);
            changed(Feature.BLOCK_POSE, off, block);
            require(off.size() > block.size() && block.size() == 1, "the shield is hidden while the sword blocks");
            List<Call> blockhit = hands(true, sword, shield, InteractionHand.OFF_HAND, 5, 0.5f);
            require(NativeOldAnimations.APPLIED.contains(Feature.BLOCKHIT) && moved(block, blockhit), "Blockhitting: the swing shows on the blocking sword");
            module.option(Feature.BLOCKHIT).set(false);
            require(!moved(block, hands(true, sword, shield, InteractionHand.OFF_HAND, 5, 0.5f)), "Blockhitting off: no swing while blocking (1.8)");
            module.option(Feature.BLOCKHIT).set(true);
            List<Call> low = hands(true, ItemStack.EMPTY, shield, null, 0, 0);
            require(NativeOldAnimations.APPLIED.contains(Feature.LOW_SHIELD), "Low Shield applies to a held shield");
            module.option(Feature.LOW_SHIELD).set(false);
            require(moved(low, hands(true, ItemStack.EMPTY, shield, null, 0, 0)), "Low Shield lowers the shield");
            module.option(Feature.LOW_SHIELD).set(true);

            // No attack-cooldown dip: just after an attack the equip animation keeps the item up.
            float dipped = equipAfterAttack(false, sword), kept = equipAfterAttack(true, sword);
            require(kept > dipped && NativeOldAnimations.APPLIED.contains(Feature.NO_COOLDOWN_DIP), "No attack-cooldown dip keeps the item up");

            // Instant sneak camera: one camera tick reaches the sneaking eye height.
            require(camera.entity() == player, "the camera follows the player");
            player.setPose(Pose.STANDING);
            float standing = player.getEyeHeight();
            float eased = sneakTick(false, camera, standing), instant = sneakTick(true, camera, standing);
            require(instant == player.getEyeHeight() && eased > instant && NativeOldAnimations.APPLIED.contains(Feature.INSTANT_SNEAK),
                "Instant sneak camera drops within one tick (instant=" + instant + ", eyeHeight=" + player.getEyeHeight() + ", eased=" + eased + ", standing=" + standing + ", applied=" + NativeOldAnimations.APPLIED + ", pose=" + player.getPose() + ", shift=" + player.isShiftKeyDown() + ")");
            // A crouch the server echoes after the sneak key is up (a quick tap): the 1.7 camera stays up; vanilla eases down.
            player.input.keyPresses = Input.EMPTY;
            NativeOldAnimations.module().setEnabled(true);
            camera.eyeHeight = camera.eyeHeightOld = standing;
            camera.tick();
            require(camera.eyeHeight == standing, "Instant sneak camera: a server's late crouch echo does not drop the camera");
            player.setPose(poseBefore);

            // No heart flashing: the health bar's blink flag.
            require(heartsBlink(false, hud) && !heartsBlink(true, hud) && NativeOldAnimations.APPLIED.contains(Feature.NO_HEART_FLASH),
                "No heart flashing clears the hearts' blink");

            // Low Fire: the burning overlay is drawn lower.
            CameraRenderState view = new CameraRenderState();
            view.orientation = new Quaternionf();
            view.pos = Vec3.ZERO;
            off = fire(false);
            List<Call> lowered = fire(true);
            require(NativeOldAnimations.APPLIED.contains(Feature.LOW_FIRE) && moved(off, lowered), "Low Fire lowers the fire overlay");

            // Third person, through the real entity renderer: the sword block, 1.7 held items and red armour on hurt.
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            float[] armOff = new float[2], armOn = new float[2];
            int[] redOff = new int[1], redOn = new int[1];
            off = player(false, sword, shield, view, armOff, redOff);
            List<Call> third = player(true, sword, shield, view, armOn, redOn);
            require(!icon(off) && icon(third) && NativeOldAnimations.APPLIED.contains(Feature.THIRD_PERSON), "1.7 third-person items: the 1.7 held sword");
            // 1.7's blocking arm, read from the model after the whole setupAnim (other mods' arm animations included): pitched
            // 3π/10 down without the head's pitch (the standing player's walk and idle bob add a few hundredths) and no inward turn.
            require(Math.abs(armOn[0] + 0.9424779f) < 0.15f && Math.abs(armOn[1] - com.thelads.core.client.OldAnimations.BLOCKING_ARM_YAW) < 1e-3f,
                "1.7 third-person items: the 1.7 blocking arm (pitch " + armOn[0] + ", yaw " + armOn[1] + ", swinging " + mc.player.swinging + ")");
            require(redOn[0] > redOff[0] && NativeOldAnimations.APPLIED.contains(Feature.RED_ARMOUR), "Red armour on hurt tints the armour");

            // 2D dropped items: flat items become the 1.7 icon; blocks stay 3D.
            off = dropped(false, Items.APPLE, view);
            changed(Feature.DROPPED_2D, off, dropped(true, Items.APPLE, view));
            require(!icon(dropped(true, Items.STONE, view)), "dropped blocks keep their 3D model");

            LoggerFactory.getLogger("TheLadsCore").info("Lads 1.7 animations probe END: {} passed, 0 failed (real game methods, module off then on;"
                + " client-only items, use and pose, all restored)", passed);
            return passed;
        } finally {
            player.stopUsingItem();
            worn.forEach(player::setItemSlot);
            hands.mainHandItem = mainShown;
            hands.offHandItem = offShown;
            hands.mainHandHeight = mainHeight;
            hands.oMainHandHeight = mainHeightOld;
            hands.offHandHeight = offHeight;
            hands.oOffHandHeight = offHeightOld;
            camera.eyeHeight = eye;
            camera.eyeHeightOld = eyeOld;
            hud.healthBlinkTime = blinkTime;
            lastHealthField.set(hud, lastHealth);
            displayHealthField.set(hud, displayHealth);
            healthTimeField.set(hud, healthTime);
            player.setPose(poseBefore);
            player.attackStrengthTicker = strength;
            player.itemSwapTicker = swap;
            options.forEach(Option::load);
            module.setEnabled(enabledBefore);
            module.setLastModified(modifiedBefore);
            legacy.setEnabled(legacyBefore);
            legacy.setLastModified(legacyModified);
            if (itemPhysics != null) {
                itemPhysics.setEnabled(itemPhysicsBefore);
                itemPhysics.setLastModified(itemPhysicsModified);
            }
            NativeOldAnimations.APPLIED.clear();
        }
    }

    private static ItemInHandRenderer shownHands() {
        return Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer();
    }

    /** First-person hands through the real renderArmWithItem, with these items, use ticks and main-hand swing. */
    private static List<Call> hands(boolean enabled, ItemStack main, ItemStack offhand, InteractionHand use, int usedTicks, float swing)
            throws ReflectiveOperationException {
        LocalPlayer player = prepare(enabled, main, offhand, use, usedTicks);
        ItemInHandRenderer shown = shownHands();
        shown.mainHandItem = main;
        shown.offHandItem = offhand;
        shown.mainHandHeight = shown.oMainHandHeight = shown.offHandHeight = shown.oOffHandHeight = 1; // fully raised
        List<Call> calls = new ArrayList<>();
        try {
            for (InteractionHand hand : InteractionHand.values()) {
                ItemStack stack = hand == InteractionHand.MAIN_HAND ? main : offhand;
                if (hand == InteractionHand.OFF_HAND && stack.isEmpty()) continue;
                ((OldAnimationsQaInvoker) shown).ladsQaArm(player, 1, 0, hand, hand == InteractionHand.MAIN_HAND ? swing : 0, stack, 0,
                    new PoseStack(), recorder(calls), LIGHT);
            }
        }
        finally { player.stopUsingItem(); }
        return calls;
    }

    /** This client's held items and use for one probe run; clears the applied-feature record. */
    private static LocalPlayer prepare(boolean enabled, ItemStack main, ItemStack offhand, InteractionHand use, int usedTicks)
            throws ReflectiveOperationException {
        LocalPlayer player = Minecraft.getInstance().player;
        NativeOldAnimations.module().setEnabled(enabled);
        NativeOldAnimations.APPLIED.clear();
        player.stopUsingItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        player.setItemInHand(InteractionHand.OFF_HAND, offhand);
        if (use != null) {
            player.startUsingItem(use);
            player.useItemRemaining = player.getUseItem().getUseDuration(player) - usedTicks;
        }
        return player;
    }

    /** The main hand's equip height one tick after an attack. */
    private static float equipAfterAttack(boolean enabled, ItemStack sword) throws ReflectiveOperationException {
        LocalPlayer player = prepare(enabled, sword, ItemStack.EMPTY, null, 0);
        ItemInHandRenderer hands = shownHands();
        hands.mainHandItem = sword;
        hands.mainHandHeight = 1;
        // The attack cooldown restarts as an attack restarts it: the equip dip reads itemSwapTicker (getItemSwapScale) too.
        player.attackStrengthTicker = 0;
        player.itemSwapTicker = 0;
        hands.tick();
        return hands.mainHandHeight;
    }

    /** The camera's eye height one tick after the player starts sneaking. */
    private static float sneakTick(boolean enabled, Camera camera, float standing) throws ReflectiveOperationException {
        NativeOldAnimations.module().setEnabled(enabled);
        NativeOldAnimations.APPLIED.clear();
        Minecraft.getInstance().player.setPose(Pose.CROUCHING);
        Minecraft.getInstance().player.input.keyPresses = new Input(false, false, false, false, false, true, false); // the sneak key
        camera.eyeHeight = camera.eyeHeightOld = standing;
        camera.tick();
        return camera.eyeHeight;
    }

    /** The blink flag renderPlayerHealth passes to the hearts while vanilla blinks. */
    private static boolean heartsBlink(boolean enabled, Gui hud) throws ReflectiveOperationException {
        NativeOldAnimations.module().setEnabled(enabled);
        NativeOldAnimations.APPLIED.clear();
        hud.healthBlinkTime = hud.tickCount + 3; // (blink - tick) / 3 is odd: vanilla blinks
        NativeOldAnimations.lastHeartsBlink = enabled;
        // 1.21.11: the health bar method directly; the whole HUD layer skips hearts in creative.
        MemberQa12111.method(Gui.class, "method_1760", "(Lnet/minecraft/class_332;)V", GuiGraphics.class)
            .invoke(hud, new GuiGraphics(Minecraft.getInstance(), new GuiRenderState(), 0, 0));
        return NativeOldAnimations.lastHeartsBlink;
    }

    /** The first-person burning overlay through the real renderFire: each vertex it writes. */
    private static List<Call> fire(boolean enabled) {
        NativeOldAnimations.module().setEnabled(enabled);
        NativeOldAnimations.APPLIED.clear();
        Minecraft mc = Minecraft.getInstance();
        List<Call> calls = new ArrayList<>();
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class)
                return method.getName().equals("equals") ? proxy == args[0] : method.getName().equals("hashCode") ? System.identityHashCode(proxy) : "QA vertices";
            if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
            if (args != null && args.length == 3 && args[0] instanceof Float x && args[1] instanceof Float y && args[2] instanceof Float z)
                calls.add(new Call("vertex", null, -1, new Matrix4f().translation(x, y, z)));
            return method.getReturnType() == VertexConsumer.class ? proxy : null;
        };
        VertexConsumer vertices = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(), new Class<?>[]{VertexConsumer.class}, handler);
        MultiBufferSource buffers = type -> vertices;
        ScreenEffectQaInvoker.ladsQaFire(new PoseStack(), buffers,
            mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(Blocks.FIRE.defaultBlockState()));
        return calls;
    }

    /** This player through the entity render dispatcher, hurt, holding a sword while blocking with a shield. */
    private static List<Call> player(boolean enabled, ItemStack sword, ItemStack shield, CameraRenderState view, float[] arm, int[] red)
            throws ReflectiveOperationException {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = prepare(enabled, sword, shield, InteractionHand.OFF_HAND, 5);
        // Standing still for the arm reading: a QA world that is still settling (slow start) left the walk swing in the arm pitch.
        player.walkAnimation.stop();
        List<Call> calls = new ArrayList<>();
        try {
            var dispatcher = mc.getEntityRenderDispatcher();
            EntityRenderState state = dispatcher.extractEntity(player, 1);
            AvatarRenderState avatar = (AvatarRenderState) state;
            int flags = ((NativeOldAnimations.State) state).lads$oldAnimations();
            if (enabled) require((flags & NativeOldAnimations.SWORD_BLOCK) != 0 && avatar.leftHandItemState.isEmpty() != avatar.rightHandItemState.isEmpty()
                && (avatar.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT ? avatar.rightArmPose : avatar.leftArmPose) == HumanoidModel.ArmPose.BLOCK,
                "third person: the sword blocks and the shield hides");
            else require(flags == 0, "module off: no 1.7 third-person flags");
            avatar.hasRedOverlay = true;
            dispatcher.submit(state, view, 0, 0, 0, new PoseStack(), recorder(calls));
            var limb = ((HumanoidModel<?>) ((LivingEntityRenderer<?, ?, ?>) dispatcher.getRenderer(state)).getModel()).getArm(avatar.mainArm);
            arm[0] = limb.xRot;
            arm[1] = limb.yRot;
            // Undyed iron armour is drawn white; hurt, it takes the body's red.
            red[0] = (int) calls.stream().filter(call -> call.method().equals("submitModel") && call.tint() == NativeOldAnimations.HURT_TINT).count();
        } finally { player.stopUsingItem(); }
        return calls;
    }

    /** A client-only dropped item (never added to the level) through the entity render dispatcher. */
    private static List<Call> dropped(boolean enabled, net.minecraft.world.item.Item item, CameraRenderState view) {
        Minecraft mc = Minecraft.getInstance();
        NativeOldAnimations.module().setEnabled(enabled);
        NativeOldAnimations.APPLIED.clear();
        ItemEntity entity = new ItemEntity(mc.level, mc.player.getX(), mc.player.getY(), mc.player.getZ(), new ItemStack(item));
        entity.setId(Integer.MAX_VALUE - 160); // extraction seeds the model by entity id; the entity is never added to the level
        List<Call> calls = new ArrayList<>();
        var dispatcher = mc.getEntityRenderDispatcher();
        dispatcher.submit(dispatcher.extractEntity(entity, 1), view, 0, 0, 0, new PoseStack(), recorder(calls));
        return calls;
    }

    private static void changed(Feature feature, List<Call> off, List<Call> on) {
        require(!icon(off) && icon(on) && moved(off, on) && NativeOldAnimations.APPLIED.contains(feature),
            feature.option + ": vanilla with the module off, the 1.7 placement with it on");
    }

    /** An item drawn with no display transform: the 1.7 placement. */
    private static boolean icon(List<Call> calls) {
        return calls.stream().anyMatch(call -> call.context() == ItemDisplayContext.NONE);
    }

    private static boolean moved(List<Call> a, List<Call> b) {
        if (a.size() != b.size()) return true;
        for (int i = 0; i < a.size(); i++) {
            Matrix4f left = a.get(i).pose(), right = b.get(i).pose();
            if (left != null && right != null && !left.equals(right, 1e-4f)) return true;
        }
        return false;
    }

    /** A collector that records each submission instead of drawing it. */
    private static SubmitNodeCollector recorder(List<Call> calls) {
        InvocationHandler handler = (proxy, method, args) -> {
            // Runtime names are intermediary: tell the calls apart by shape, not by name.
            if (method.getReturnType().isInstance(proxy) && method.getDeclaringClass() != Object.class) return proxy;
            if (method.getDeclaringClass() == Object.class)
                return method.getName().equals("equals") ? proxy == args[0] : method.getName().equals("hashCode") ? System.identityHashCode(proxy) : "QA recorder";
            if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
            ItemDisplayContext context = null;
            Matrix4f pose = null;
            if (args != null) for (Object arg : args) {
                if (arg instanceof PoseStack stack && pose == null) pose = new Matrix4f(stack.last().pose());
                if (arg instanceof ItemDisplayContext display) context = display;
            }
            boolean model = args != null && args.length == 10 && args[0] instanceof net.minecraft.client.model.Model && args[6] instanceof Integer;
            calls.add(new Call(model ? "submitModel" : method.getName(), context, model ? (int) args[6] : -1, pose));
            return null;
        };
        return (SubmitNodeCollector) Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(), new Class<?>[]{SubmitNodeCollector.class}, handler);
    }

    private static void require(boolean value, String name) {
        if (!value) throw new IllegalStateException("1.7 Animations: " + name);
        passed++;
    }
}
