package sscextras.items.potions;

import java.util.function.Supplier;
import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.*;
import net.minecraft.potion.*;
import net.minecraft.recipe.*;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.world.World;

/** Three unmodified drinkable bottles plus one empty bucket; native crafting returns the three bottles. */
public class PotionBucketRecipe extends SpecialCraftingRecipe {
    private final Supplier<Potion> potion;
    private final Supplier<Item> bucket;
    private final Supplier<RecipeSerializer<?>> serializer;
    public PotionBucketRecipe(Identifier id, CraftingRecipeCategory category, Supplier<Potion> potion,
                              Supplier<Item> bucket, Supplier<RecipeSerializer<?>> serializer) {
        super(id, category); this.potion = potion; this.bucket = bucket; this.serializer = serializer;
    }
    @Override public boolean matches(RecipeInputInventory inventory, World world) {
        int bottles = 0, buckets = 0;
        for (int i = 0; i < inventory.size(); i++) {
            var stack = inventory.getStack(i);
            if (stack.isEmpty()) continue;
            if (stack.isOf(Items.BUCKET)) buckets++;
            else if (stack.isOf(Items.POTION) && PotionUtil.getPotion(stack) == potion.get()
                    && PotionUtil.getCustomPotionEffects(stack).isEmpty()) bottles++;
            else return false;
        }
        return bottles == 3 && buckets == 1;
    }
    @Override public ItemStack craft(RecipeInputInventory inventory, DynamicRegistryManager registries) { return bucket.get().getDefaultStack(); }
    @Override public boolean fits(int width, int height) { return width * height >= 4; }
    @Override public RecipeSerializer<?> getSerializer() { return serializer.get(); }
    @Override public DefaultedList<ItemStack> getRemainder(RecipeInputInventory inventory) {
        var remainder = DefaultedList.ofSize(inventory.size(), ItemStack.EMPTY);
        for (int i = 0; i < inventory.size(); i++) if (inventory.getStack(i).isOf(Items.POTION)) remainder.set(i, Items.GLASS_BOTTLE.getDefaultStack());
        return remainder;
    }
}
