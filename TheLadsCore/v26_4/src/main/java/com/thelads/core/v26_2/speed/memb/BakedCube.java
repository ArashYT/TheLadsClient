package com.thelads.core.v26_2.speed.memb;

import net.minecraft.client.model.geom.ModelPart;

/** One finished box of an entity model and the texture size it was made for. */
public record BakedCube(int textureWidth, int textureHeight, ModelPart.Cube cube) {}
