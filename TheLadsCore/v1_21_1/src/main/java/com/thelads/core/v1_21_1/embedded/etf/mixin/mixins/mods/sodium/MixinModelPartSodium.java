package com.thelads.core.v1_21_1.embedded.etf.mixin.mixins.mods.sodium;

import org.spongepowered.asm.mixin.Mixin;

// 1.21.1: Sodium 0.8 has no EntityRenderer.render(ModelPart) of its own, it draws cuboids from the vanilla
// ModelPart.render, so MixinModelPart already covers it.
import com.thelads.core.v1_21_1.embedded.etf.mixin.CancelTarget;

@Mixin(value = CancelTarget.class)
public abstract class MixinModelPartSodium { }
