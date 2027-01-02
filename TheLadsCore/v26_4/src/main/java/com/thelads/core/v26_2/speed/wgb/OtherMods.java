package com.thelads.core.v26_2.speed.wgb;

import java.util.List;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.ClassInfo;

/** Whether another mod changes the code a shortcut here stands in for, or adds world generation code of its own. */
public final class OtherMods {
    private OtherMods() {}

    /**
     * True when a mod other than ours or Fabric API has a mixin in {@code target}, or when that cannot be found out. Ask only
     * after {@code target} was loaded, and keep the answer.
     */
    public static boolean change(Class<?> target) {
        try {
            ClassInfo info = ClassInfo.forName(target.getName().replace('.', '/'));
            if (info == null) return true;
            for (IMixinInfo mixin : info.getAppliedMixins()) {
                String name = mixin.getClassName();
                if (!name.startsWith("com.thelads.") && !name.startsWith("net.fabricmc.")) return true;
            }
            return false;
        } catch (Throwable unreadable) {
            return true;
        }
    }

    /** True when a mod registered its own kind of feature, structure or generator: its code may not stand several threads. */
    public static boolean addGenerators() {
        for (Registry<?> registry : List.<Registry<?>>of(
                BuiltInRegistries.FEATURE_TYPE, BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, BuiltInRegistries.BLOCK_STATE_PROVIDER_TYPE,
                BuiltInRegistries.FOLIAGE_PLACER_TYPE, BuiltInRegistries.TRUNK_PLACER_TYPE, BuiltInRegistries.ROOT_PLACER_TYPE,
                BuiltInRegistries.TREE_DECORATOR_TYPE, BuiltInRegistries.STRUCTURE_TYPE, BuiltInRegistries.STRUCTURE_PIECE,
                BuiltInRegistries.STRUCTURE_PROCESSOR, BuiltInRegistries.STRUCTURE_POOL_ELEMENT, BuiltInRegistries.CHUNK_GENERATOR)) {
            if (!vanillaOnly(registry.keySet())) return true;
        }
        return false;
    }

    /** True when this world has only the game's own features and structures (data packs can add more of the known kinds). */
    public static boolean vanillaWorld(RegistryAccess access) {
        return vanillaOnly(access.lookupOrThrow(Registries.FEATURE).keySet())
                && vanillaOnly(access.lookupOrThrow(Registries.PLACED_FEATURE).keySet())
                && vanillaOnly(access.lookupOrThrow(Registries.STRUCTURE).keySet());
    }

    private static boolean vanillaOnly(Set<Identifier> ids) {
        for (Identifier id : ids) if (!id.getNamespace().equals("minecraft")) return false;
        return true;
    }
}
