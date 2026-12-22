package com.thelads.core.v1_21_11.feature;

import com.thelads.core.client.ItemModelGaps;
import java.util.List;
import net.minecraft.client.renderer.block.model.BlockElement;
import org.joml.Vector3f;

/** Item Model Gap Fix: widens each one-face side element of a generated item model. */
public final class SideElements {
    public static List<BlockElement> overlapped(List<BlockElement> elements) {
        return elements.stream().map(SideElements::overlapped).toList();
    }

    private static BlockElement overlapped(BlockElement element) {
        if (element.faces().size() != 1) return element;
        var direction = element.faces().keySet().iterator().next();
        var a = element.from();
        var b = element.to();
        float[] from = {a.x(), a.y(), a.z()}, to = {b.x(), b.y(), b.z()};
        ItemModelGaps.overlap(from, to, -direction.getStepX(), direction.getStepY());
        return new BlockElement(new Vector3f(from[0], from[1], from[2]), new Vector3f(to[0], to[1], to[2]), element.faces(), element.rotation(), element.shade(), element.lightEmission());
    }
}
