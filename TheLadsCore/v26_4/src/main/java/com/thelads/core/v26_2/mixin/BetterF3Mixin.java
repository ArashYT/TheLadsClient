package com.thelads.core.v26_2.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.feature.NativeBetterF3;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.debug.DebugColumn;
import net.minecraft.client.gui.components.debug.DebugGroupContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Better F3 on 26.4: collects each column's lines/facts fed to DebugColumn.add and renders them via NativeBetterF3
 * when enabled (or records vanilla HudCover bounds when disabled), sliding out when closed.
 */
@Mixin(DebugScreenOverlay.class)
public class BetterF3Mixin {
    @Shadow @Final private Font font;
    @Shadow @Final private DebugColumn leftColumn;
    @Shadow @Final private DebugColumn rightColumn;

    @Shadow private Level getLevel() { throw new AssertionError(); }
    @Shadow private LevelChunk getClientChunk() { throw new AssertionError(); }
    @Shadow private LevelChunk getServerChunk() { throw new AssertionError(); }

    @Unique private final List<String> lads$leftLines = new ArrayList<>();
    @Unique private final List<String> lads$rightLines = new ArrayList<>();
    @Unique private boolean lads$hadDebug;

    @Inject(method = "extractRenderState", at = @At("HEAD"), require = 1)
    private void lads$betterF3Closed(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        NativeBetterF3.closed(graphics, font);
    }

    @Inject(method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/debug/DebugColumn;newFrame()V", ordinal = 0),
        require = 1)
    private void lads$beginDebugColumns(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        lads$leftLines.clear();
        lads$rightLines.clear();
        lads$hadDebug = false;
    }

    @WrapOperation(method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/debug/DebugColumn;add(Lnet/minecraft/client/gui/components/debug/DebugGroupContents;Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"),
        require = 1)
    private void lads$captureDebugGroup(DebugColumn column, DebugGroupContents group, GuiGraphicsExtractor graphics, Font f, int maxWidth, Operation<Void> original) {
        List<String> target = column == leftColumn ? lads$leftLines : lads$rightLines;
        if (!target.isEmpty()) target.add("");
        for (String line : group.lines()) target.add(line);
        for (var fact : group.facts()) {
            target.add(fact.getFirst() + ": " + fact.getSecond().getString());
        }
        lads$hadDebug = true;
        if (!NativeBetterF3.enabled()) {
            original.call(column, group, graphics, f, maxWidth);
        }
    }

    @Inject(method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;nextStratum()V", ordinal = 1),
        require = 1)
    private void lads$emitDebugColumns(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!lads$hadDebug) return;
        lads$emitColumn(graphics, lads$leftLines, true);
        lads$emitColumn(graphics, lads$rightLines, false);
    }

    @Unique
    private void lads$emitColumn(GuiGraphicsExtractor graphics, List<String> lines, boolean left) {
        if (lines.isEmpty()) return;
        int width = graphics.guiWidth();
        int mark = com.thelads.core.client.hud.HudCover.mark();
        if (NativeBetterF3.enabled()) {
            NativeBetterF3.draw(graphics, font, lines, left, width, getLevel(), getClientChunk(), getServerChunk());
        } else {
            com.thelads.core.client.hud.HudCover.debugColumn(lines, left, width, font::width);
        }
        var pose = graphics.pose();
        com.thelads.core.client.hud.HudCover.scaleSince(mark, pose.m00(), pose.m11(), pose.m20(), pose.m21());
    }
}
