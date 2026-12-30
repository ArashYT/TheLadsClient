package com.thelads.core.v1_21_1.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * A mod's block that asks for an impossible state when placed must not take the game down (Mystic's Biomes chrysalis on a
 * floor or ceiling: its facing is horizontal only). Null means "cannot be placed here", as for any vanilla block.
 */
@Mixin(BlockItem.class)
public abstract class BlockPlacementGuardMixin121 {
    @Unique
    private static final Set<Item> LADS_BROKEN_PLACEMENT = ConcurrentHashMap.newKeySet();

    @WrapMethod(method = "getPlacementState")
    private BlockState lads$guardPlacement(BlockPlaceContext context, Operation<BlockState> original) {
        try {
            return original.call(context);
        } catch (IllegalArgumentException e) {
            Item item = (Item) (Object) this;
            if (LADS_BROKEN_PLACEMENT.add(item)) {
                LoggerFactory.getLogger("TheLadsCore").warn("[Lads] {} cannot be placed there: its mod asked for an impossible state",
                        BuiltInRegistries.ITEM.getKey(item), e);
            }
            return null;
        }
    }
}
