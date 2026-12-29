package com.thelads.core.v26_2.mcopt.reflex;

import com.thelads.core.config.ConfigManager;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** The switches: with both off (the default) none of the Reflex mixins is applied and the class Reflex is never loaded. */
public final class ReflexMixinPlugin implements IMixinConfigPlugin {
    private static final boolean OTHER_MOD = otherMod();
    /** 0 off, 1 on, 2 on + boost: -Dlads.reflex=off|on|boost if given (anything else, "false" too, is off), else the saved setting. */
    public static final int MODE = OTHER_MOD ? 0 : mode(System.getProperty("lads.reflex"));
    /** -Dlads.antilag=on */
    public static final boolean ANTI_LAG = !OTHER_MOD && "on".equalsIgnoreCase(System.getProperty("lads.antilag"));
    public static final boolean ANY = MODE != 0 || ANTI_LAG;

    private static int mode(String property) {
        if (property == null) {
            try {
                int saved = ConfigManager.savedReflexMode();
                if (ConfigManager.syncReflexGate(FabricLoader.getInstance().getConfigDir().toFile(), saved)) {
                    org.slf4j.LoggerFactory.getLogger("TheLadsCore").info("[Lads Reflex] setting changed outside the game ({}): the class cache follows on the next start", saved);
                }
                return saved;
            } catch (Throwable t) {
                return 0; // never break launching
            }
        }
        return switch (property.toLowerCase(Locale.ROOT)) {
            case "on" -> 1;
            case "boost" -> 2;
            default -> 0;
        };
    }

    /** The mods InputLatency26 stands down for. */
    private static boolean otherMod() {
        for (String id : new String[] {"reflex", "reflexantilag", "reflex_antilag", "antilag"}) {
            if (FabricLoader.getInstance().isModLoaded(id)) return true;
        }
        return false;
    }

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return ANY; }
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
