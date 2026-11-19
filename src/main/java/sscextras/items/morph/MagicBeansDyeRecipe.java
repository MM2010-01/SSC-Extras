package sscextras.items.morph;

import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.util.Identifier;

/** Retains the existing serializer and recipe identity while sharing the dye contract. */
public final class MagicBeansDyeRecipe extends AnatomyDyeRecipe {
    public MagicBeansDyeRecipe(Identifier id, CraftingRecipeCategory category) {
        super(id, category, MagicBeans.ITEM, () -> MagicBeans.DYE_RECIPE);
    }
}
