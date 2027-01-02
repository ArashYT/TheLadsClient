package com.thelads.core.v26_2.speed.enta.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.enta.CubeSink;
import java.nio.ByteOrder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@SpeedMixin(feature = "render.modelFast", rivals = {"sodium", "embeddium", "iris", "vulkanmod", "acceleratedrendering", "physicsmod"})
@Mixin(BufferBuilder.class)
public abstract class EntityBufferMixin implements CubeSink {
    @Shadow @Final private ByteBufferBuilder buffer;
    @Shadow private long vertexPointer;
    @Shadow private int vertices;
    @Shadow @Final private PrimitiveTopology primitiveTopology;
    @Shadow @Final private boolean entityFormat;
    @Shadow @Final private int vertexSize;
    @Shadow private int elementsToFill;
    @Shadow private boolean building;

    /** Anything unusual, errors included, is left to vanilla's own addVertex. */
    @Override
    public long lads$speed$enta$claim(int count) {
        if (!this.entityFormat || this.vertexSize != VERTEX || !this.building || this.primitiveTopology == PrimitiveTopology.LINES
                || this.vertices != 0 && this.elementsToFill != 0 || this.vertices > 16777215 - count
                || ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN) {
            return 0L;
        }
        long first = this.buffer.reserve(count * VERTEX);
        this.vertices += count;
        this.vertexPointer = first + (count - 1L) * VERTEX;
        return first;
    }
}
