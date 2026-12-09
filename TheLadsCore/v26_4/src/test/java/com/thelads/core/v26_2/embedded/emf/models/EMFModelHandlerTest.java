package com.thelads.core.v26_2.embedded.emf.models;

import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.resources.Identifier;

public final class EMFModelHandlerTest {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("Check failed: " + message);
        }
    }

    public static void main(String[] args) {
        EMFModelHandler handler = new EMFModelHandler(null);
        ModelLayerLocation chestLayer = new ModelLayerLocation(Identifier.withDefaultNamespace("chest"), "main");

        for (int i = 1; i <= 100; i++) {
            check(!handler.isLayerCreationSpammed(chestLayer),
                    "attempt " + i + " should not be treated as spam");
        }
        check(handler.isLayerCreationSpammed(chestLayer),
                "attempt 101 should be treated as spam");
        check(handler.isLayerCreationSpammed(chestLayer),
                "attempt 102 should still be treated as spam");

        handler.resetLayerAttempts();

        for (int i = 1; i <= 100; i++) {
            check(!handler.isLayerCreationSpammed(chestLayer),
                    "after resetLayerAttempts(), attempt " + i + " should not be treated as spam");
        }
        check(handler.isLayerCreationSpammed(chestLayer),
                "after resetLayerAttempts(), attempt 101 should be treated as spam again");
    }
}
