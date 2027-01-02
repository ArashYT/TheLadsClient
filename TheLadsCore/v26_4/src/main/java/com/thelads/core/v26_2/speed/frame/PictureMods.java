package com.thelads.core.v26_2.speed.frame;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** What mods that change the picture are doing right now. A mod that is there but cannot be asked counts as active. */
final class PictureMods {
    private static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");
    private static final boolean FLASHBACK = FabricLoader.getInstance().isModLoaded("flashback");
    private static final MethodHandle SHADER_PACK = IRIS ? shaderPackQuestion() : null;
    private static final MethodHandle REPLAY = FLASHBACK ? question("com.moulberry.flashback.Flashback", "isInReplay") : null;

    private PictureMods() {}

    /** Shader packs may slant the rain. */
    static boolean shaderPack() { return IRIS && ask(SHADER_PACK); }

    /** A Flashback replay or export, which can put other weather in place. */
    static boolean replay() { return FLASHBACK && ask(REPLAY); }

    private static boolean ask(MethodHandle question) {
        if (question == null) return true;
        try {
            return (boolean) question.invokeExact();
        } catch (Throwable t) {
            return true;
        }
    }

    private static MethodHandle question(String owner, String method) {
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName(owner), method, MethodType.methodType(boolean.class));
        } catch (Throwable t) {
            LoggerFactory.getLogger("TheLadsCore").warn("Lads speed: cannot ask {}.{}: {}", owner, method, t.toString());
            return null;
        }
    }

    private static MethodHandle shaderPackQuestion() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            return MethodHandles.publicLookup().findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (Throwable t) {
            LoggerFactory.getLogger("TheLadsCore").warn("Lads speed: cannot ask Iris about its shader pack: {}", t.toString());
            return null;
        }
    }
}
