package com.thelads.core.v26_2.speed.enta;

import com.thelads.core.perf.speed.enta.SharedCorners;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3fc;

/** The parts of a model box that never change, laid out for {@link CubeWriter}. Immutable, so boxes may share it. */
public final class CubeShape {
    static final int MAX_FACES = 6;

    /** The faces this was made from: another mod may give the box new ones. */
    private final ModelPart.Polygon[] source;
    /** 0 when the box has an unusual shape and stays with vanilla. */
    final int faces;
    final int[] cornerOf;
    final float[] corners;
    final float[] uv;
    final Vector3fc[] normals;

    private CubeShape(ModelPart.Polygon[] source, int faces, int[] cornerOf, float[] corners, float[] uv, Vector3fc[] normals) {
        this.source = source;
        this.faces = faces;
        this.cornerOf = cornerOf;
        this.corners = corners;
        this.uv = uv;
        this.normals = normals;
    }

    public boolean isOf(ModelPart.Polygon[] polygons) {
        return source == polygons;
    }

    static CubeShape of(ModelPart.Polygon[] polygons) {
        int faces = polygons.length;
        boolean usual = faces > 0 && faces <= MAX_FACES;
        for (int f = 0; usual && f < faces; f++) usual = polygons[f].vertices().length == 4;
        if (!usual) return new CubeShape(polygons, 0, null, null, null, null);

        float[] xyz = new float[faces * 12];
        float[] uv = new float[faces * 8];
        Vector3fc[] normals = new Vector3fc[faces];
        int v = 0;
        for (int f = 0; f < faces; f++) {
            normals[f] = polygons[f].normal();
            for (ModelPart.Vertex vertex : polygons[f].vertices()) {
                xyz[v * 3] = vertex.worldX();
                xyz[v * 3 + 1] = vertex.worldY();
                xyz[v * 3 + 2] = vertex.worldZ();
                uv[v * 2] = vertex.u();
                uv[v * 2 + 1] = vertex.v();
                v++;
            }
        }
        SharedCorners shared = SharedCorners.of(xyz);
        return new CubeShape(polygons, faces, shared.cornerOf, shared.corners, uv, normals);
    }
}
