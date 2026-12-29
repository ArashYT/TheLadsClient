package com.thelads.core.v26_2.mcopt.xaero.mixin;

import com.thelads.core.v26_2.mcopt.xaero.XaeroSlice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Pseudo
@Mixin(targets = "xaero.common.minimap.write.MinimapWriter", remap = false)
public class MinimapWriterSliceMixin {
    @ModifyConstant(method = "onRender()V", constant = @Constant(longValue = 50L), remap = false, require = 0)
    private long lads$sliceWrite(long original) {
        return XaeroSlice.writerMillis(original);
    }
}
