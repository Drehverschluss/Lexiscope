package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.RecipeViewer;
import com.mojang.blaze3d.platform.InputConstants;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiKeyMapping;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** JEI, tested with 19.76: an item on the screen opens its recipes or its uses. JEI finds this class by itself, without JEI nobody ever loads it. */
@JeiPlugin
public final class JeiRecipes implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "recipes");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        RecipeViewer.set(new Viewer(runtime));
    }

    @Override
    public void onRuntimeUnavailable() {
        RecipeViewer.set(null);
    }

    private record Viewer(IJeiRuntime runtime) implements RecipeViewer {
        private IJeiKeyMapping mapping(boolean uses) {
            return uses ? runtime.getKeyMappings().getShowUses() : runtime.getKeyMappings().getShowRecipe();
        }

        /** JEI remembers the screen below its own one and goes back to it. If there is nothing to show, it stays closed. */
        @Override
        public void show(ItemStack item, boolean uses) {
            runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory().createFocus(uses ? RecipeIngredientRole.INPUT : RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, item.copyWithCount(1)));
        }

        @Override
        public boolean isFor(InputConstants.Key key, boolean uses) {
            return mapping(uses).isActiveAndMatches(key);
        }

        @Override
        public Component key(boolean uses) {
            return mapping(uses).getTranslatedKeyMessage();
        }
    }
}
