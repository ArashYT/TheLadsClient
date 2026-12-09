package com.thelads.core.v26_2.feature;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.client.OldAnimations;
import com.thelads.core.client.OldAnimations.Held;
import com.thelads.core.client.OldAnimations.Use;
import com.thelads.core.modules.OldAnimationsModule;
import com.thelads.core.modules.OldAnimationsModule.Feature;
import com.thelads.core.modules.OldAnimationsModule.Platform;
import java.util.EnumSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.FoodOnAStickItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import org.joml.Quaternionf;

/** 1.7 Animations on 26.x: the mixins ask here, and the PoseStack replays the recipes in {@link OldAnimations}. */
public final class NativeOldAnimations {
    private static final Platform MODERN = Platform.MODERN;
    /** Entity render state flags set at extraction: what the 1.7 placement prepared for the submit hooks. */
    static final int DROPPED = 1, RIGHT_ICON = 2, LEFT_ICON = 4, SWORD_BLOCK = 8;
    /** Features whose hook changed what the game drew; the QA probe clears and reads it. */
    static final EnumSet<Feature> APPLIED = EnumSet.noneOf(Feature.class);
    /** The blink flag the last health bar was drawn with (QA). */
    static boolean lastHeartsBlink;
    private static final ItemStackRenderState[] ICONS = {new ItemStackRenderState(), new ItemStackRenderState()};
    /** Both arms' rotations as the 1.7 sword block left them, re-applied after other model mods (NotEnoughAnimations). */
    private static final float[] BLOCKING_ARMS = new float[6];
    private static Object blockingModel;
    /** Swing while using items: the attack key was pressed during the current use (cleared once no item is in use). */
    static boolean attacked;
    private NativeOldAnimations() {}

    /** Extraction flags carried on every entity render state (OldAnimationsStateMixin). */
    public interface State {
        int lads$oldAnimations();
        void lads$oldAnimations(int flags);
    }

    static OldAnimationsModule module() {
        return NativeQualityOfLife.module(OldAnimationsModule.NAME) instanceof OldAnimationsModule module ? module : null;
    }

    static boolean active(Feature feature) {
        OldAnimationsModule module = module();
        return module != null && module.active(feature, MODERN);
    }

    /**
     * First person, at submitArmWithItem's item draw (the pose is inside its push): the display context to draw with,
     * {@code NONE} once the pose holds the 1.7 placement, or null to draw nothing (the sword blocks, the shield hides).
     */
    public static ItemDisplayContext firstPerson(LivingEntity player, InteractionHand hand, ItemStack item, float partial, float swing,
                                                 float equip, PoseStack pose, ItemDisplayContext vanilla) {
        OldAnimationsModule module = module();
        if (module == null || !module.isEnabled()) return vanilla;
        boolean block = swordBlocking(player);
        if (block && hand == InteractionHand.OFF_HAND && player.getUsedItemHand() == InteractionHand.OFF_HAND) return null; // the shield hides
        Use use = block && hand == InteractionHand.MAIN_HAND ? Use.BLOCK : use(player, hand, item);
        Held held = held(item);
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        if (use == null || !module.iconPlacement(MODERN, use, held) || kept(player, item)
            || OldAnimations.legacySwingPlaces(NativeQualityOfLife.enabled("LegacySwing"), use, item.getItem() instanceof BlockItem)
            || !flat(icon(player, hand, arm, item))) {
            if (item.getItem() instanceof ShieldItem && module.active(Feature.LOW_SHIELD, MODERN)) {
                pose.translate(0, -0.25f, 0);
                APPLIED.add(Feature.LOW_SHIELD);
            }
            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            if (use == Use.BLOCK && module.iconPlacement(MODERN, use, held) && !kept(player, item)) {
                // A block or a 3D model (a pack's, a mod's) blocks: the 1.7 block and its swing move it from where vanilla holds it.
                pose.popPose();
                pose.pushPose();
                float shown = module.swingShown(MODERN, use, swing, attacked);
                OldAnimations.hand(sink(pose), side, equip, shown, use, player.getUseItemRemainingTicks(), partial, item.getUseDuration(player));
                OldAnimations.toModernHand(sink(pose), side);
                if (shown > 0) APPLIED.add(Feature.BLOCKHIT);
                APPLIED.add(Feature.BLOCK_POSE);
            } else if (attacked && swing > 0 && player.isUsingItem() && player.getUsedItemHand() == hand
                && module.active(use == Use.BLOCK ? Feature.BLOCKHIT : Feature.SWING_WHILE_USING, MODERN)) {
                // Any other use vanilla or a mod draws (a spyglass, a trident, a shield, a 3D bow): the attack swing turns the whole
                // use pose about the hand.
                org.joml.Matrix4f drawn = new org.joml.Matrix4f(pose.last().pose());
                pose.popPose();
                pose.pushPose();
                org.joml.Matrix4f usePose = new org.joml.Matrix4f(pose.last().pose()).invert().mul(drawn); // from the arm origin
                OldAnimations.swingOverUse(sink(pose), side, swing);
                pose.mulPose(usePose);
                APPLIED.add(use == Use.BLOCK ? Feature.BLOCKHIT : Feature.SWING_WHILE_USING);
            }
            return vanilla;
        }
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        OldAnimations.Sink out = sink(pose);
        // Held (idle, or a use 1.7 just held the item through): over vanilla's arm and swing, LegacySwing's when it is on (a block
        // item stays vanilla's then: legacySwingPlaces), and whatever the item or another mod placed there.
        if (use == Use.NONE) OldAnimations.fromModernHand(out, side);
        else {
            pose.popPose(); // eating, blocking, drawing: back to the arm origin (submitArmWithItem's own push), dropping vanilla's use pose
            pose.pushPose();
            float shown = module.swingShown(MODERN, use, swing, attacked);
            OldAnimations.hand(out, side, equip, shown, use, player.getUseItemRemainingTicks(), partial, item.getUseDuration(player));
            if (shown > 0) APPLIED.add(use == Use.BLOCK ? Feature.BLOCKHIT : Feature.SWING_WHILE_USING);
        }
        OldAnimations.item(out, side, held == Held.ROD);
        APPLIED.add(use == Use.BLOCK ? Feature.BLOCK_POSE : use == Use.EAT_DRINK ? Feature.EAT_DRINK
            : use == Use.BOW || held == Held.BOW ? Feature.BOW : held == Held.ROD ? Feature.ROD : Feature.HELD_ITEMS);
        return ItemDisplayContext.NONE;
    }

    /** 26.3 resolves first-person items at extraction for their hand context: the item as firstPerson resolved it for the 1.7 placement. */
    public static ItemStackRenderState firstPersonIcon(InteractionHand hand) {
        return ICONS[hand.ordinal()];
    }

    /**
     * The item as vanilla holds it in this hand (a model picked by display context, as a modded gun's 3D hand model, is the hand's),
     * with no display transform: what the 1.7 placement draws. One state per hand: a submitted item reads its state until the frame
     * is drawn.
     */
    private static ItemStackRenderState icon(LivingEntity player, InteractionHand hand, HumanoidArm arm, ItemStack item) {
        ItemStackRenderState icon = ICONS[hand.ordinal()];
        Minecraft.getInstance().getItemModelResolver().updateForLiving(icon, item,
            arm == HumanoidArm.RIGHT ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, player);
        bare(icon);
        return icon;
    }

    /** Drops every layer's display transform: the item's own centred mesh, drawn as an item resolved for NONE, as 1.7 placed it. */
    private static void bare(ItemStackRenderState item) {
        for (int i = 0; i < item.activeLayerCount; i++) item.layers[i].setItemTransform(ItemTransform.NO_TRANSFORM);
        item.displayContext = ItemDisplayContext.NONE;
    }

    /**
     * A flat icon (a generated sprite one pixel thick, as drawn with no display transform): 1.7's recipes place flat items only.
     * Blocks, special and entity models (shields, banners, skulls, tridents: their 1 px cubes look thin) and 3D models keep vanilla's.
     */
    static boolean flat(ItemStackRenderState item) {
        if (item.isEmpty() || item.usesBlockLight()) return false;
        for (int i = 0; i < item.activeLayerCount; i++) if (item.layers[i].specialRenderer != null) return false;
        return item.getModelBoundingBox().getZsize() < 0.1;
    }

    /**
     * Always vanilla's placement: spears thrust (a modern-only attack 1.7 never had), vanilla aims a loaded crossbow, and the riptide
     * spin is vanilla's. A crossbow is otherwise held and drawn as a 1.7 bow.
     */
    private static boolean kept(LivingEntity entity, ItemStack item) {
        return item.is(ItemTags.SPEARS) || item.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(item) || entity.isAutoSpinAttack();
    }

    /**
     * Minecraft.startUseItem while the attack key mines a block (ClientTickMixin): true lets a held item's 1.7 use (a shield's
     * block, a bow, food) start at once, as it does when looking at air.
     */
    public static boolean useWhileMining(LivingEntity player) {
        OldAnimationsModule module = module();
        if (module == null || player == null) return false;
        for (InteractionHand hand : InteractionHand.values()) if (module.useWhileMining(action(player.getItemInHand(hand)))) return true;
        return false;
    }

    /**
     * Swing while using items and Blockhitting (Minecraft.handleKeybinds, ClientTickMixin): the attack key was pressed while an item
     * is in use. Vanilla drops that click; with the option on, the main arm swings over the use with the held item's attack swing, on
     * this client only (26.3 sends no swing packet): the use goes on and the server sees what vanilla sends, nothing.
     */
    public static void attackClicked(LocalPlayer player) {
        OldAnimationsModule module = module();
        if (module == null || !player.isUsingItem()) return;
        Use use = action(player.getUseItem());
        // A use with no 1.7 pose (a spyglass, a trident, a mod's own animation) swings too, over the pose vanilla draws.
        if (use == null || use == Use.NONE ? !module.active(Feature.SWING_WHILE_USING, MODERN) : !module.swingOnAttack(MODERN, use)) return;
        attacked = true;
        player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
    }

    /** Every client tick: a new use starts without an attack; Hold to swing swings while the attack key is held (drawn only). */
    public static void tick(LocalPlayer player) {
        if (player == null || !player.isUsingItem()) attacked = false;
        Minecraft mc = Minecraft.getInstance();
        if (player == null || mc.gui.screen() != null || player.isSpectator() || !mc.options.keyAttack.isDown() || !active(Feature.HOLD_SWING)) return;
        if (player.isUsingItem()) attackClicked(player);
        else player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false); // halfway rule, no packet
    }

    /** The 1.7 pose an item's use draws (OldAnimations.use, by behaviour): null when it keeps vanilla's. */
    private static Use action(ItemStack item) {
        return OldAnimations.use(item.getUseAnimation().name(), item.getItem() instanceof BowItem);
    }

    /**
     * The 26.x triggers for the 1.7 sword block: any item in the main hand (a sword, a tool, a block, a mod's item) while the off
     * hand blocks with a shield, or a main-hand item that blocks itself (vanilla blocking: a server gives swords the blocks_attacks
     * component). An empty main hand has nothing to block with: the shield stays.
     */
    static boolean swordBlocking(LivingEntity entity) {
        if (!(active(Feature.BLOCK_POSE) || active(Feature.BLOCKHIT)) || !entity.isUsingItem()) return false;
        ItemStack used = entity.getUseItem();
        if (used.getUseAnimation() != ItemUseAnimation.BLOCK) return false;
        return entity.getUsedItemHand() == InteractionHand.MAIN_HAND ? !(used.getItem() instanceof ShieldItem)
            : !entity.getMainHandItem().isEmpty() && !kept(entity, entity.getMainHandItem());
    }

    /** 1.7's EnumAction for this hand: NONE when idle; null for a shield's block (the sword block above draws it, else vanilla). */
    private static Use use(LivingEntity entity, InteractionHand hand, ItemStack item) {
        if (!entity.isUsingItem() || entity.getUseItemRemainingTicks() <= 0 || entity.getUsedItemHand() != hand) return Use.NONE;
        Use use = action(item);
        return use == Use.BLOCK && item.getItem() instanceof ShieldItem ? null : use;
    }

    static Held held(ItemStack item) {
        if (item.getItem() instanceof BowItem || item.getItem() instanceof CrossbowItem) return Held.BOW;
        if (item.getItem() instanceof FishingRodItem || item.getItem() instanceof FoodOnAStickItem) return Held.ROD;
        // 1.7.10 isFull3D: swords, tools, sticks, bones and blaze rods.
        if (item.is(ItemTags.SWORDS) || item.is(ItemTags.AXES) || item.is(ItemTags.PICKAXES) || item.is(ItemTags.SHOVELS)
            || item.is(ItemTags.HOES) || item.is(Items.STICK) || item.is(Items.BONE) || item.is(Items.BLAZE_ROD)) return Held.TOOL;
        return Held.ITEM;
    }

    /** No attack-cooldown dip: the swap scale the equip animation reads. */
    public static float equipScale(float vanilla) {
        OldAnimationsModule module = module();
        float scale = module == null ? vanilla : module.equipScale(MODERN, vanilla);
        if (scale != vanilla) APPLIED.add(Feature.NO_COOLDOWN_DIP);
        return scale;
    }

    /** No heart flashing: vanilla's health-bar blink flag. */
    public static boolean heartsBlink(boolean vanilla) {
        OldAnimationsModule module = module();
        lastHeartsBlink = module == null ? vanilla : module.heartsBlink(MODERN, vanilla);
        if (lastHeartsBlink != vanilla) APPLIED.add(Feature.NO_HEART_FLASH);
        return lastHeartsBlink;
    }

    /**
     * Instant sneak camera, each Camera.tick: 1.7's step towards the eye height instead of vanilla's half-way ease. Your own sneak
     * follows your keys, as in 1.7 and 1.8 (Player.getDesiredPose: the sneak key, or no room to stand), not the pose a server sends
     * back a tick or more later, which after a quick sneak tap would crouch the player again and drop the camera a second time.
     */
    public static float eyeHeight(Entity entity, float previous, float vanilla) {
        if (!active(Feature.INSTANT_SNEAK)) return vanilla;
        float target = entity.getEyeHeight();
        if (entity instanceof LocalPlayer player && (player.getPose() == Pose.STANDING || player.getPose() == Pose.CROUCHING)) {
            boolean crouch = player.isShiftKeyDown() && !player.getAbilities().flying
                || !player.isSpectator() && !player.isPassenger()
                && !player.level().noCollision(player, player.getDimensions(Pose.STANDING).makeBoundingBox(player.position()).deflate(1.0E-7));
            target = player.getEyeHeight(crouch ? Pose.CROUCHING : Pose.STANDING);
        }
        float eye = OldAnimations.sneakEyeHeight(previous, target);
        if (eye != vanilla) APPLIED.add(Feature.INSTANT_SNEAK);
        return eye;
    }

    /** Low Fire: lower the first-person fire overlay. */
    public static boolean lowFire() {
        if (!active(Feature.LOW_FIRE)) return false;
        APPLIED.add(Feature.LOW_FIRE);
        return true;
    }

    /** The hurt overlay's result on white (red over the colour at 0.7): what a hurt body shows, as a colour multiplier. */
    static final int HURT_TINT = 0xFFFFB3B3;

    /** Red armour on hurt: humanoid armour layers take the body's hurt red (as a tint: armour is drawn without the overlay). */
    public static int armourColor(EquipmentClientInfo.LayerType type, Object state, int vanilla) {
        if (type != EquipmentClientInfo.LayerType.HUMANOID && type != EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS
            && type != EquipmentClientInfo.LayerType.HUMANOID_BABY || !(state instanceof LivingEntityRenderState living)) return vanilla;
        OldAnimationsModule module = module();
        if (module == null || !module.tintArmour(MODERN, living.hasRedOverlay ? 1 : 0, 0)) return vanilla;
        APPLIED.add(Feature.RED_ARMOUR);
        return ARGB.multiply(vanilla, HURT_TINT);
    }

    /** ItemEntityRenderer extraction: a flat item is re-resolved without a display transform for the 1.7 icon. */
    public static void droppedItem(ItemEntity entity, ItemEntityRenderState state) {
        int flags = 0;
        ItemStackRenderState item = state.item;
        // blocks keep their 3D model; Item Physics, when on, lays every dropped item down itself
        if (active(Feature.DROPPED_2D) && !NativeItemPhysics.renders() && !item.isEmpty() && !item.usesBlockLight()) {
            var resolver = Minecraft.getInstance().getItemModelResolver();
            resolver.updateForNonLiving(item, entity.getItem(), ItemDisplayContext.NONE, entity);
            // 3D outside the ground context (a trident, a spyglass): vanilla again.
            if (!flat(item)) resolver.updateForNonLiving(item, entity.getItem(), ItemDisplayContext.GROUND, entity);
            else flags = DROPPED;
        }
        ((State) state).lads$oldAnimations(flags);
    }

    /** ItemEntityRenderer submit, at vanilla's draw: the 1.7 Fast-graphics icon facing the camera; false lets vanilla draw. */
    public static boolean droppedItem(ItemEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, int light, float cameraYaw) {
        if ((((State) state).lads$oldAnimations() & DROPPED) == 0) return false;
        pose.popPose(); // back to the entity origin (submit's own push), dropping vanilla's bob and spin
        pose.pushPose();
        OldAnimations.droppedItem(sink(pose), state.ageInTicks, state.bobOffset, cameraYaw);
        state.item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        APPLIED.add(Feature.DROPPED_2D);
        return true;
    }

    /** AvatarRenderer extraction: the third-person sword block (arm poses, hidden shield) and flat held items re-resolved for 1.7. */
    public static void thirdPerson(LivingEntity entity, AvatarRenderState state) {
        int flags = 0;
        if (active(Feature.THIRD_PERSON)) {
            HumanoidArm main = state.mainArm, off = main.getOpposite();
            if (swordBlocking(entity)) {
                flags = SWORD_BLOCK;
                boolean shield = entity.getUsedItemHand() == InteractionHand.OFF_HAND; // the shield arm goes empty, its shield hidden
                if (main == HumanoidArm.RIGHT) state.rightArmPose = HumanoidModel.ArmPose.BLOCK; else state.leftArmPose = HumanoidModel.ArmPose.BLOCK;
                if (shield) {
                    if (main == HumanoidArm.RIGHT) state.leftArmPose = HumanoidModel.ArmPose.EMPTY; else state.rightArmPose = HumanoidModel.ArmPose.EMPTY;
                    itemState(state, off).clear();
                }
            }
            var resolver = Minecraft.getInstance().getItemModelResolver();
            for (HumanoidArm arm : HumanoidArm.values()) {
                ItemStackRenderState item = itemState(state, arm);
                ItemStack stack = entity.getItemHeldByArm(arm);
                if (item.isEmpty() || item.usesBlockLight() || kept(entity, stack)) continue; // blocks keep vanilla
                bare(item); // vanilla's own in-hand model (picked for this context) without its display transform
                if (!flat(item)) resolver.updateForLiving(item, stack,
                    arm == HumanoidArm.RIGHT ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND, entity);
                else flags |= arm == HumanoidArm.RIGHT ? RIGHT_ICON : LEFT_ICON;
            }
        }
        ((State) state).lads$oldAnimations(flags);
    }

    private static ItemStackRenderState itemState(ArmedEntityRenderState state, HumanoidArm arm) {
        return arm == HumanoidArm.RIGHT ? state.rightHandItemState : state.leftHandItemState;
    }

    /**
     * ItemInHandLayer, at vanilla's item draw: true once the pose holds 1.7's third-person placement (draw with NONE).
     * {@code pivot}: the pose right after the layer's translateToHand, where 1.7's frames start.
     */
    public static boolean thirdPersonItem(ArmedEntityRenderState state, ItemStack stack, HumanoidArm arm, PoseStack pose, PoseStack.Pose pivot) {
        int flags = ((State) state).lads$oldAnimations();
        if ((flags & (arm == HumanoidArm.RIGHT ? RIGHT_ICON : LEFT_ICON)) == 0) return false;
        pose.last().set(pivot); // drops vanilla's hand transforms
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        Held held = held(stack);
        OldAnimations.thirdPersonHand(sink(pose), side);
        OldAnimations.thirdPersonItem(sink(pose), side, held, (flags & SWORD_BLOCK) != 0 && arm == state.mainArm && held == Held.TOOL);
        APPLIED.add(Feature.THIRD_PERSON);
        return true;
    }

    /**
     * PlayerModel.setupAnim, right after vanilla's pose: 1.7's sword-blocking arm only pitches; vanilla's block also follows the
     * head and turns 30° in. Both arms are kept for {@link #reapplyBlockingArms}.
     */
    public static void blockingArm(HumanoidRenderState state, HumanoidModel<?> model) {
        blockingModel = null;
        if ((((State) state).lads$oldAnimations() & SWORD_BLOCK) == 0) return;
        boolean right = state.mainArm == HumanoidArm.RIGHT;
        ModelPart arm = right ? model.rightArm : model.leftArm;
        // Remove exactly vanilla poseBlockingArm's extra terms; the swing and crouch added after it stay.
        arm.xRot -= Math.clamp(model.head.xRot, -1.3962634F, 0.43633232F);
        arm.yRot += OldAnimations.BLOCKING_ARM_YAW - (right ? -30 : 30) * Mth.DEG_TO_RAD - Math.clamp(model.head.yRot, -0.5235988F, 0.5235988F);
        ModelPart[] arms = {model.rightArm, model.leftArm};
        for (int i = 0; i < 2; i++) {
            BLOCKING_ARMS[i * 3] = arms[i].xRot;
            BLOCKING_ARMS[i * 3 + 1] = arms[i].yRot;
            BLOCKING_ARMS[i * 3 + 2] = arms[i].zRot;
        }
        blockingModel = model;
        APPLIED.add(Feature.THIRD_PERSON);
    }

    /**
     * PlayerModel.setupAnim return, after other mods' arm animations: the 1.7 sword block's arms win. NotEnoughAnimations
     * otherwise eases the arm in from its last pose and re-poses the (hidden) shield arm from the player's real shield use.
     */
    public static void reapplyBlockingArms(HumanoidModel<?> model) {
        if (blockingModel != model) return;
        blockingModel = null;
        ModelPart[] arms = {model.rightArm, model.leftArm};
        for (int i = 0; i < 2; i++) {
            arms[i].xRot = BLOCKING_ARMS[i * 3];
            arms[i].yRot = BLOCKING_ARMS[i * 3 + 1];
            arms[i].zRot = BLOCKING_ARMS[i * 3 + 2];
        }
    }

    static OldAnimations.Sink sink(PoseStack pose) {
        return new OldAnimations.Sink() {
            @Override public void translate(float x, float y, float z) { pose.translate(x, y, z); }
            @Override public void rotate(float degrees, float x, float y, float z) {
                pose.rotate(new Quaternionf().rotationAxis(degrees * Mth.DEG_TO_RAD, x, y, z));
            }
            @Override public void scale(float x, float y, float z) { pose.scale(x, y, z); }
        };
    }
}
