package sscextras.items.potions;

import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.util.Identifier;
import sscextras.entities.petrification.Petrification;

/** Retains the existing serializer and recipe identity on the shared three-bottle crafting contract. */
public final class PetrificationBucketRecipe extends PotionBucketRecipe {
    public PetrificationBucketRecipe(Identifier id, CraftingRecipeCategory category) {
        super(id, category, () -> Petrification.POTION, () -> Petrification.BUCKET, () -> Petrification.BUCKET_RECIPE);
    }
}
