package com.thelads.core.v26_2.speed.enta;

/** On {@link com.mojang.blaze3d.vertex.BufferBuilder}: room for many finished entity vertices at once. */
public interface CubeSink {
    /** Bytes of one vertex in the entity format. */
    int VERTEX = 36;

    /**
     * Adds {@code count} vertices, which the caller must fill in completely.
     *
     * @return the address of the first one, or 0 when this buffer has to be written vertex by vertex (nothing was added then)
     */
    long lads$speed$enta$claim(int count);
}
