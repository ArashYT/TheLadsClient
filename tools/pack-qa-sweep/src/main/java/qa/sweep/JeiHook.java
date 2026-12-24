package qa.sweep;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Only loaded by JEI (entrypoint), so the sweep also runs without it. */
@JeiPlugin
public class JeiHook implements IModPlugin {
    private static volatile IJeiRuntime runtime;

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("ladsqa_sweep", "jei");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime r) {
        runtime = r;
    }

    static boolean ready() {
        return runtime != null;
    }

    static void show(ItemStack stack, boolean usages) {
        runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory().createFocus(
                usages ? RecipeIngredientRole.INPUT : RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack));
    }
}
