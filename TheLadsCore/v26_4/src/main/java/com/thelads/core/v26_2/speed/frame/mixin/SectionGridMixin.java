package com.thelads.core.v26_2.speed.frame.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.frame.GridLines;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.RotatingSectionStorage;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. When the camera enters another section the game checks every section of
 * the view distance; only the columns that left the window hold new ones. The first moves are checked in full.
 */
@SpeedMixin(feature = "frame.lessGarbage", rivals = {"sodium", "embeddium", "rubidium", "vulkanmod", "nvidium",
    "immersive_portals", "immersive_portals_core", "imm_ptl", "brokenportals"})
@Mixin(RotatingSectionStorage.class)
abstract class SectionGridMixin<T extends RotatingSectionStorage.Value> {
    @Unique private static int lads$speed$frame$checked;

    @Shadow @Final private int radius;
    @Shadow @Final private int minY;
    @Shadow @Final private int maxY;
    @Shadow @Final private int sectionGridSizeXZ;
    @Shadow private SectionPos centerSectionPos;

    @Shadow public abstract T getValue(int sectionX, int sectionY, int sectionZ);

    @WrapMethod(method = "repositionCenter(Lnet/minecraft/core/SectionPos;)Z")
    private boolean lads$speed$frame$movedColumns(SectionPos center, Operation<Boolean> game) {
        SectionPos before = centerSectionPos;
        // Before the first move the sections do not stand where the grid says.
        if (!SpeedFeature.FRAME_LESS_GARBAGE.on() || before.x() == Integer.MIN_VALUE || center.equals(before)) return game.call(center);
        try {
            lads$speed$frame$move(before, center);
            return true;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.FRAME_LESS_GARBAGE, t);
            centerSectionPos = before; // the game's pass then puts every section right
            return game.call(center);
        }
    }

    @Unique
    private void lads$speed$frame$move(SectionPos before, SectionPos center) {
        int size = sectionGridSizeXZ;
        int oldX = before.x() - radius, oldZ = before.z() - radius, newX = center.x() - radius, newZ = center.z() - radius;
        for (int lineX = 0; lineX < size; lineX++) {
            int fromX = GridLines.section(lineX, oldX, size), toX = GridLines.section(lineX, newX, size);
            for (int lineZ = 0; lineZ < size; lineZ++) {
                int fromZ = GridLines.section(lineZ, oldZ, size), toZ = GridLines.section(lineZ, newZ, size);
                if (fromX == toX && fromZ == toZ) continue;
                for (int y = minY; y <= maxY; y++) {
                    T section = getValue(fromX, y, fromZ); // found by the old centre, which still stands
                    long node = SectionPos.asLong(toX, y, toZ);
                    if (section.getSectionNode() != node) section.setSectionNode(node);
                }
            }
        }
        centerSectionPos = center;
        if (lads$speed$frame$checked >= 4) return;
        lads$speed$frame$checked++;
        for (int x = newX; x < newX + size; x++) for (int z = newZ; z < newZ + size; z++) for (int y = minY; y <= maxY; y++) {
            if (getValue(x, y, z).getSectionNode() != SectionPos.asLong(x, y, z)) throw new IllegalStateException("section grid not moved right");
        }
    }
}
