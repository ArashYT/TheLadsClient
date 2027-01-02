package com.thelads.core.v26_2.speed.memb.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.memb.PositionPool;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Blocks of loaded templates that sit at the same relative position share one position object. */
@SpeedMixin(feature = "mem.templates", rivals = {"structure_layout_optimizer"})
@Mixin(StructureTemplate.class)
public abstract class StructureTemplateMixin {
    @Unique private static final PositionPool<BlockPos> lads$speed$memb$positions = new PositionPool<>();

    @WrapOperation(method = "lambda$loadPalette$0", at = @At(value = "NEW",
        target = "net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate$StructureBlockInfo"))
    private static StructureTemplate.StructureBlockInfo lads$speed$memb$sharePosition(BlockPos pos, BlockState state, CompoundTag nbt,
            Operation<StructureTemplate.StructureBlockInfo> original) {
        if (SpeedFeature.MEM_TEMPLATES.on() && pos.getClass() == BlockPos.class) {
            pos = lads$speed$memb$positions.intern(pos.getX(), pos.getY(), pos.getZ(), pos);
        }
        return original.call(pos, state, nbt);
    }
}
