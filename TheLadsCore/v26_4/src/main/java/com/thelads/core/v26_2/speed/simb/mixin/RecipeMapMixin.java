package com.thelads.core.v26_2.speed.simb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.RecipeIndex;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** See {@link RecipeIndex}. The first searches of each kind and a few later ones are compared with the game's. */
@SpeedMixin(feature = "sim.recipes", rivals = {"fastsuite"})
@Mixin(RecipeMap.class)
public abstract class RecipeMapMixin {
    @Unique private volatile RecipeIndex lads$speed$simb$index;

    @WrapMethod(method = "getRecipesFor")
    private <I extends RecipeInput, T extends Recipe<I>> Stream<RecipeHolder<T>> lads$speed$simb$shortlist(
            RecipeType<T> type, I input, Level level, Operation<Stream<RecipeHolder<T>>> original) {
        if (!SpeedFeature.SIM_RECIPES.on() || input.isEmpty()) return original.call(type, input, level);
        RecipeIndex.Kind kind;
        Stream<RecipeHolder<T>> found;
        try {
            RecipeIndex index = lads$speed$simb$index;
            if (index == null || !index.current()) lads$speed$simb$index = index = new RecipeIndex();
            kind = index.kind(type, ((RecipeMap) (Object) this).byType(type));
            if (kind.small()) return original.call(type, input, level);
            found = kind.matching(input, level);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.SIM_RECIPES, t);
            return original.call(type, input, level);
        }
        if (!kind.check.next()) return found;
        List<RecipeHolder<T>> vanilla = original.call(type, input, level).toList();
        List<RecipeHolder<T>> own = found.toList();
        boolean same = own.size() == vanilla.size();
        for (int i = 0; same && i < own.size(); i++) same = own.get(i) == vanilla.get(i);
        if (!same) SpeedFeature.fail(SpeedFeature.SIM_RECIPES, new IllegalStateException("found " + own.size() + " recipes, the game " + vanilla.size()));
        return vanilla.stream();
    }
}
