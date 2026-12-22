// Derived from Optimized Cushions Backport 1.0.0 (commit a6de9cc) by NikitaCartes (MIT); see META-INF/lads-sources/cushions/LICENSE.
package com.thelads.core.v1_21_1.embedded.cushions.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;

// 1.21.1: LevelRenderer has no removeTransientBlocksInSection; RenderSectionMixin (setCompiled) commits the baked cushions.
@Mixin(LevelRenderer.class)
public class LevelRendererMixin {}
