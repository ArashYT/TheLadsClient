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
        var from = new Vector3f(element.from());
        var to = new Vector3f(element.to());
        ItemModelGaps.overlap(from, to, -direction.getStepX(), direction.getStepY());
        return new BlockElement(from, to, element.faces(), element.rotation(), element.shade(), element.lightEmission());
    }
}
