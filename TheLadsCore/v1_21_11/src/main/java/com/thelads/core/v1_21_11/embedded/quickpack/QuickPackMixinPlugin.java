package com.thelads.core.v1_21_11.embedded.quickpack;

import com.thelads.core.v1_21_11.embedded.EmbeddedMixinPlugin;

public final class QuickPackMixinPlugin extends EmbeddedMixinPlugin {
    @Override
    protected String originalModId() {
        return "quick-pack";
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if ("false".equalsIgnoreCase(System.getProperty("lads.quickpack"))) {
            return false;
        }
        return super.shouldApplyMixin(targetClassName, mixinClassName);
    }
}
