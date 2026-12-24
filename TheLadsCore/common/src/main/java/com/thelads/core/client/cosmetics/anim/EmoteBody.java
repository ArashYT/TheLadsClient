package com.thelads.core.client.cosmetics.anim;

import static com.thelads.core.client.cosmetics.anim.Emote.*;

import com.thelads.core.modules.CosmeticsModule;

/**
 * First person while emoting: the player's own third-person model is drawn, without its head, moved back so the camera (which stays
 * at the eyes) is not inside it. The versions ask here whether, and how far.
 */
public final class EmoteBody {
    /** How far behind the camera the neck is kept, in model pixels. */
    public static final float BACK = 4;
    /** A version sets this when tr7zw's First-person Model is installed and switched on: it draws the body itself. */
    public static java.util.function.BooleanSupplier otherMod = () -> false;
    private static CosmeticsModule cosmetics;

    private EmoteBody() {}

    /** The option is on (and no other mod draws the body). */
    public static boolean enabled() {
        CosmeticsModule module = cosmetics;
        if (module == null) cosmetics = module = CosmeticsModule.get();
        return module.firstPersonBody.get() && !otherMod.getAsBoolean();
    }

    /** The local player with this pose shows its body in first person. */
    public static boolean shows(EmotePose pose) { return pose != null && pose.weight > 0 && enabled(); }

    /** tr7zw's First-person Model installed: true unless its API says it is switched off. */
    public static java.util.function.BooleanSupplier firstPersonModel() {
        java.lang.reflect.Method enabled;
        try {
            enabled = Class.forName("dev.tr7zw.firstperson.api.FirstPersonAPI").getMethod("isEnabled");
        } catch (ReflectiveOperationException | LinkageError e) {
            return () -> true;
        }
        return () -> {
            try {
                return (Boolean) enabled.invoke(null);
            } catch (ReflectiveOperationException e) {
                return true;
            }
        };
    }

    /** A neck lowered this far (model pixels) puts the torso well under the camera: nothing to move away from. */
    private static final float LOW = 6;

    /**
     * How far to move the model back (model pixels, +z in the renderer's model space). Upright, BACK plus however far the pose brings
     * the neck forward. The lower the pose takes the neck, the less: a bent torso stays where it is, seen from above, instead of
     * sliding out of view behind the camera.
     */
    public static float shift(EmotePose pose) {
        float forward = Math.max(0, -(pose.v[ROOT + 2] + pose.v[ch(BODY, Z)]) * pose.weight);
        float drop = (pose.v[ROOT + 1] + pose.v[ch(BODY, Y)]) * pose.weight;
        return (BACK + forward) * Math.max(0, Math.min(1, 1 - drop / LOW));
    }
}
