package com.thelads.core.v1_21_1.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.slf4j.LoggerFactory;

/**
 * Keeps model lookups stable while one item is being drawn. With ModernFix dynamic_resources,
 * {@code ModelManager.getModel} can return a new instance on every call, so a mod that re-enters
 * {@code ItemRenderer.render} until it sees its replacement model (Cobbledex 1.3.0) recurses forever.
 * Render thread only.
 */
public final class ItemRenderModels121 {
    public static final int MAX_DEPTH = 64;
    private static final HashMap<ModelResourceLocation, BakedModel> MEMO = new HashMap<>();
    private static final Set<ResourceLocation> STOPPED = new HashSet<>();
    private static int depth;

    private ItemRenderModels121() {
    }

    /** Returns false when called off the render thread; nothing is counted then. */
    public static boolean enter() {
        if (!RenderSystem.isOnRenderThread()) {
            return false;
        }
        depth++;
        return true;
    }

    public static void exit() {
        if (--depth == 0) {
            MEMO.clear();
        }
    }

    public static boolean tooDeep(ItemStack stack) {
        if (depth <= MAX_DEPTH) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (STOPPED.add(id)) {
            LoggerFactory.getLogger("TheLadsCore").warn("[Lads] item render recursion stopped for {}", id);
        }
        return true;
    }

    /** The first model seen for a key wins until the outermost item render returns. */
    public static BakedModel stable(ModelResourceLocation key, BakedModel model) {
        if (model == null || !RenderSystem.isOnRenderThread() || depth == 0) {
            return model;
        }
        BakedModel first = MEMO.putIfAbsent(key, model);
        return first != null ? first : model;
    }
}
