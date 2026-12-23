package com.thelads.core.v1_21_1.embedded.etf.mixin;


import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import com.thelads.core.v1_21_1.embedded.EmbeddedMixinPlugin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


// The Lads: embedded copy, applies nothing while the original entity_texture_features jar is installed
public class Plugin extends EmbeddedMixinPlugin {

    private static final Logger log = LoggerFactory.getLogger(Plugin.class);

    @Override
    protected String originalModId() {
        return "entity_texture_features";
    }

    @Override
    public void onLoad(final String mixinPackage) {
        super.onLoad(mixinPackage);
        MixinExtrasBootstrap.init(); // Initialize Mixin Extras if it isn't already initialized
    }

    @Override
    public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        if (!super.shouldApplyMixin(targetClassName, mixinClassName)) return false;
        return !targetClassName.equals("com.thelads.core.v1_21_1.embedded.etf.mixin.CancelTarget");
    }
}
