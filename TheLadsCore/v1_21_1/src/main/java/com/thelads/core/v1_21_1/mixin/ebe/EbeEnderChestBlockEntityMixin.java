package com.thelads.core.v1_21_1.mixin.ebe;

import com.thelads.core.v1_21_1.feature.ebe.BakedBlockEntities121;
import net.minecraft.world.level.block.entity.ChestLidController;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(EnderChestBlockEntity.class)
public abstract class EbeEnderChestBlockEntityMixin implements BakedBlockEntities121.LidHolder {
    @Shadow @Final private ChestLidController chestLidController;

    @Override
    public ChestLidController lads$lid() { return chestLidController; }
}
