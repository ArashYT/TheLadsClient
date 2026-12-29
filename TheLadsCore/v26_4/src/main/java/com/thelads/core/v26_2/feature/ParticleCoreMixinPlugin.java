package com.thelads.core.v26_2.feature;

import com.thelads.core.v26_2.embedded.EmbeddedMods;
import com.thelads.core.v26_2.embedded.EmbeddedMixinPlugin;
import com.thelads.core.v26_2.mcopt.frame.FrameMixinPlugin;
import java.nio.file.Files;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/**
 * Lads Particle Core's mixins (mixin/particlecore) apply only without the real Particle Core mod: NativeParticleCore stands
 * down next to it anyway, and its hooks would still run per particle per frame on the same methods that mod hooks.
 * QuadParticleRenderStateMixin is also skipped when Sodium/Embeddium is loaded unless QA vertex forcing/capture is active.
 */
public final class ParticleCoreMixinPlugin extends EmbeddedMixinPlugin {
    private boolean skipQuadWithSodium;

    @Override protected String originalModId() { return "particle_core"; }

    @Override
    public void onLoad(String mixinPackage) {
        super.onLoad(mixinPackage);
        FabricLoader loader = FabricLoader.getInstance();
        boolean sodium = loader.isModLoaded("sodium") || loader.isModLoaded("embeddium");
        boolean qaForce = "1".equals(System.getenv("LADS_PARTICLE_CORE_FORCE_VERTICES"))
            || Files.exists(loader.getGameDir().resolve(".lads-qa-capture-particles"));
        skipQuadWithSodium = sodium && !qaForce;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!super.shouldApplyMixin(targetClassName, mixinClassName) || !EmbeddedMods.active("particlecore") || !EmbeddedMods.active("particle-core")) {
            return false;
        }
        // lads.particleNoBox: these three are replaced by their NoBox variants in mcopt/frame.
        if (FrameMixinPlugin.PARTICLE_NO_BOX && (mixinClassName.endsWith(".particlecore.SingleQuadParticleStyleMixin")
                || mixinClassName.endsWith(".particlecore.ParticleLightMixin") || mixinClassName.endsWith(".particlecore.QuadParticleGroupMixin"))) {
            return false;
        }
        if (skipQuadWithSodium && mixinClassName.endsWith(".QuadParticleRenderStateMixin")) {
            LoggerFactory.getLogger("TheLadsCore").info("[Lads] skipped inert mixin QuadParticleRenderStateMixin (sodium/embeddium loaded)");
            return false;
        }
        return true;
    }
}
