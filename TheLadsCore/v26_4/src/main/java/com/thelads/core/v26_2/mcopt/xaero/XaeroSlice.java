package com.thelads.core.v26_2.mcopt.xaero;

import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Tighter ceiling on the time budgets Xaero's map writers and texture uploads already have. Xaero's own loops keep their cursors
 * and do at least what they did at their shortest budget, so work over the ceiling happens on a later frame. Render thread only.
 */
public final class XaeroSlice implements IMixinConfigPlugin {
    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("lads.xaeroSlice", "true"));
    private static final long SLICE_NANOS = (long) (Double.parseDouble(System.getProperty("lads.xaeroSliceMs", "1.0")) * 1_000_000.0);

    /** Both writers compute their budget as min(elapsed ms, 50) * 86960 ns; this replaces the 50. */
    public static long writerMillis(long original) {
        return mapOpen() ? original : Math.min(original, SLICE_NANOS / 86960L);
    }

    /** MapProcessor's upload deadline is a quarter of this window; 3 ms is Xaero's own smallest window. */
    public static long uploadWindow(long original) {
        return mapOpen() ? original : Math.min(original, Math.max(SLICE_NANOS * 4L, 3_000_000L));
    }

    private static boolean mapOpen() {
        var screen = Minecraft.getInstance().gui.screen();
        return screen != null && screen.getClass().getName().startsWith("xaero.map.");
    }

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return ENABLED; }
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
