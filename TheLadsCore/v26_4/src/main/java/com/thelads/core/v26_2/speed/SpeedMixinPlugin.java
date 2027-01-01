package com.thelads.core.v26_2.speed;

import com.thelads.core.config.ConfigManager;
import com.thelads.core.perf.speed.Speed;
import com.thelads.core.perf.speed.SpeedFeature;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Shared by the seven {@code theladscore.v26_4.speed.<group>.mixins.json}: applies a mixin only when its {@link SpeedMixin}
 * feature was on at the start and none of its rivals is installed. The server gate of a network feature is asked at run time.
 */
public final class SpeedMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOG = LoggerFactory.getLogger("TheLadsCore");
    private static final String TAG = Type.getDescriptor(SpeedMixin.class);
    private static final Map<String, Boolean> DECIDED = new ConcurrentHashMap<>();

    static {
        try {
            if (Speed.antimatterPresent()) LOG.info("Lads speed: off, Antimatter is installed");
            if (ConfigManager.syncSpeedGate(FabricLoader.getInstance().getConfigDir().toFile())) {
                LOG.info("Lads speed: switches changed outside the game, the class cache follows on the next start");
            }
        } catch (Throwable t) {
            LOG.warn("Lads speed: switches not readable: {}", t.toString()); // never break launching
        }
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return DECIDED.computeIfAbsent(mixinClassName, SpeedMixinPlugin::applies);
    }

    private static boolean applies(String mixin) {
        try {
            AnnotationNode tag = tag(mixin);
            SpeedFeature feature = tag == null ? null : SpeedFeature.byId((String) value(tag, "feature"));
            if (feature == null) {
                LOG.error("Lads speed: {} left out, it has no @SpeedMixin with a known feature", mixin);
                return false;
            }
            if (!feature.atStart()) return false;
            if (value(tag, "rivals") instanceof List<?> rivals) {
                for (Object rival : rivals) {
                    if (FabricLoader.getInstance().isModLoaded((String) rival)) {
                        LOG.info("Lads speed: {} ({}) left to the mod '{}'", feature.id, mixin.substring(mixin.lastIndexOf('.') + 1), rival);
                        return false;
                    }
                }
            }
            return true;
        } catch (Throwable t) {
            LOG.warn("Lads speed: {} left out: {}", mixin, t.toString());
            return false;
        }
    }

    /** Read from the class file: a mixin class must not be loaded. */
    private static AnnotationNode tag(String mixin) throws IOException {
        try (InputStream in = SpeedMixinPlugin.class.getClassLoader().getResourceAsStream(mixin.replace('.', '/') + ".class")) {
            if (in == null) throw new IOException("class file not found");
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            if (node.invisibleAnnotations != null) for (AnnotationNode a : node.invisibleAnnotations) if (TAG.equals(a.desc)) return a;
            return null;
        }
    }

    private static Object value(AnnotationNode annotation, String name) {
        if (annotation.values != null) for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
            if (name.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        }
        return null;
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
