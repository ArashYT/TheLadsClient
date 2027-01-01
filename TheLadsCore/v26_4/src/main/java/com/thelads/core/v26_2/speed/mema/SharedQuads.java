package com.thelads.core.v26_2.speed.mema;

import com.thelads.core.perf.speed.SpeedFeature;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Set;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.server.packs.resources.ReloadInstance;

/**
 * mem.models. Method by vancevoj (Antimatter), rebuilt for Lads: vanilla shares the corners and the material of its quads, but
 * not the quads, so a block, its stairs and its slab each keep their own copy of the same face. Quads are records and never
 * change, so equal ones can be one.
 */
public final class SharedQuads {
    /** The record's own fields, and those Sodium adds and works out from them. */
    private static final Set<String> FIELDS = Set.of("position0", "position1", "position2", "position3", "packedUV0", "packedUV1",
        "packedUV2", "packedUV3", "direction", "materialInfo", "flags", "normal", "normalFace");
    private static final InternTable<BakedQuad, BakedQuad> QUADS = new InternTable<>(2_000_000);
    private static final LoadWindow WINDOW = new LoadWindow(true, QUADS);
    private static volatile boolean checked;

    private SharedQuads() {}

    public static BakedQuad share(BakedQuad quad) {
        if (!QUADS.isOpen() || quad == null || !SpeedFeature.MEM_MODELS.on()) return quad;
        try {
            if (!checked) {
                checkFields();
                checked = true;
            }
            return QUADS.share(quad, quad);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_MODELS, t);
            return quad;
        }
    }

    /** equals() sees only the record's fields: a mod that stores more in a quad could make two equal ones differ. */
    private static void checkFields() {
        for (Field field : BakedQuad.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && !FIELDS.contains(field.getName())) {
                throw new IllegalStateException("another mod adds '" + field.getName() + "' to quads");
            }
        }
    }

    public static void reloading(ReloadInstance reload) {
        try {
            WINDOW.follow(reload.done());
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_MODELS, t);
        }
    }
}
