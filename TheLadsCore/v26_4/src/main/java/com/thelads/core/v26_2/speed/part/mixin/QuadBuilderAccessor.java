package com.thelads.core.v26_2.speed.part.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.thelads.core.v26_2.speed.SpeedMixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "render.particleFast", rivals = {"sodium", "embeddium", "iris", "vulkanmod", "particle_core", "asyncparticles"})
@Mixin(BufferBuilder.class)
public interface QuadBuilderAccessor {
    @Accessor("buffer") ByteBufferBuilder lads$speed$part$buffer();

    @Accessor("format") VertexFormat lads$speed$part$format();

    @Accessor("primitiveTopology") PrimitiveTopology lads$speed$part$topology();

    @Accessor("building") boolean lads$speed$part$building();

    @Accessor("elementsToFill") int lads$speed$part$elementsToFill();

    @Accessor("vertices") int lads$speed$part$vertices();

    @Accessor("vertices") void lads$speed$part$vertices(int count);

    @Accessor("vertexPointer") void lads$speed$part$vertexPointer(long pointer);
}
