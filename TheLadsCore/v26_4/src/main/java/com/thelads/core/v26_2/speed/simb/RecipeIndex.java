package com.thelads.core.v26_2.speed.simb;

import com.thelads.core.perf.speed.simb.Sample;
import com.thelads.core.perf.speed.simb.Shortlist;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.Level;

/**
 * The recipes of one recipe map, findable by item. A recipe stands under every item of the one ingredient with the
 * fewest items: if none of those is in the grid, it cannot match. Recipes of a kind not known here are always tested.
 * The recipes found are still tested by their own rules, in the game's order.
 */
public final class RecipeIndex {
    private static final int WORTH_IT = 16;

    private final int tags;
    private final Map<RecipeType<?>, Kind> kinds = new ConcurrentHashMap<>();

    public RecipeIndex() { this.tags = TagEpoch.now(); }

    public boolean current() { return tags == TagEpoch.now(); }

    /** @param all every recipe of the type, in the game's order; the same collection content at every call */
    public Kind kind(RecipeType<?> type, Collection<? extends RecipeHolder<?>> all) {
        Kind kind = kinds.get(type);
        if (kind == null) {
            Kind made = new Kind(all);
            kind = kinds.putIfAbsent(type, made);
            if (kind == null) kind = made;
        }
        return kind;
    }

    public static final class Kind {
        private final RecipeHolder<?>[] recipes;
        private final Shortlist<Item> byItem;
        public final Sample check = new Sample(8, 4096);

        private Kind(Collection<? extends RecipeHolder<?>> all) {
            if (all.size() < WORTH_IT) {
                recipes = null;
                byItem = null;
                return;
            }
            recipes = all.toArray(new RecipeHolder<?>[0]);
            Shortlist.Builder<Item> builder = new Shortlist.Builder<>();
            for (int i = 0; i < recipes.length; i++) {
                List<Item> items;
                try {
                    items = rarest(recipes[i].value());
                } catch (RuntimeException e) {
                    items = null;
                }
                if (items == null) {
                    builder.always(i);
                } else {
                    for (Item item : items) builder.under(item, i);
                }
            }
            byItem = builder.build();
        }

        public boolean small() { return recipes == null; }

        /** The matching recipes, tested only as far as the stream is read. */
        @SuppressWarnings("unchecked")
        public <I extends RecipeInput, T extends Recipe<I>> Stream<RecipeHolder<T>> matching(I input, Level level) {
            Item[] items = new Item[input.size()];
            int count = 0;
            for (int i = 0; i < items.length; i++) {
                Item item = input.getItem(i).typeHolder().value();
                boolean seen = false;
                for (int j = 0; j < count && !seen; j++) seen = items[j] == item;
                if (!seen) items[count++] = item;
            }
            return Arrays.stream(byItem.candidates(items, count))
                    .mapToObj(i -> (RecipeHolder<T>) recipes[i])
                    .filter(holder -> holder.value().matches(input, level));
        }
    }

    /** The items of the ingredient with the fewest, or null when the recipe has to be tested every time. */
    private static List<Item> rarest(Recipe<?> recipe) {
        Class<?> type = recipe.getClass();
        if (type == ShapedRecipe.class) {
            return rarest(((ShapedRecipe) recipe).getIngredients().stream().flatMap(Optional::stream).toList());
        }
        if (type == ShapelessRecipe.class) return rarest(recipe.placementInfo().ingredients());
        if (type == SmeltingRecipe.class || type == BlastingRecipe.class || type == SmokingRecipe.class
                || type == CampfireCookingRecipe.class || type == StonecutterRecipe.class) {
            return rarest(List.of(((SingleItemRecipe) recipe).input()));
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static List<Item> rarest(List<Ingredient> ingredients) {
        List<Item> best = null;
        for (Ingredient ingredient : ingredients) {
            // A mod's own ingredient kind may accept more than its item list says.
            if (ingredient.getClass() != Ingredient.class) continue;
            List<Item> items = ingredient.items().map(Holder::value).toList();
            if (best == null || items.size() < best.size()) best = items;
        }
        return best;
    }
}
