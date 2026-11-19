package sscextras.items.morph;

import java.util.function.Supplier;
import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.*;
import net.minecraft.recipe.*;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

/** Exactly one anatomy item and one dye; preserve the source item's other metadata. */
public class AnatomyDyeRecipe extends SpecialCraftingRecipe {
    private final AnatomyConsumableItem item;
    private final Supplier<RecipeSerializer<?>> serializer;
    public AnatomyDyeRecipe(Identifier id, CraftingRecipeCategory category, AnatomyConsumableItem item, Supplier<RecipeSerializer<?>> serializer) {
        super(id, category); this.item = item; this.serializer = serializer;
    }
    @Override public boolean matches(RecipeInputInventory inventory, World world) {
        boolean found = false, dye = false;
        for (int i = 0; i < inventory.size(); i++) {
            var stack = inventory.getStack(i); if (stack.isEmpty()) continue;
            if (stack.isOf(item) && !found) found = true;
            else if (stack.getItem() instanceof DyeItem && !dye) dye = true;
            else return false;
        }
        return found && dye;
    }
    @Override public ItemStack craft(RecipeInputInventory inventory, DynamicRegistryManager registries) {
        ItemStack output = ItemStack.EMPTY; DyeItem dye = null;
        for (int i = 0; i < inventory.size(); i++) {
            var stack = inventory.getStack(i);
            if (stack.isOf(item)) { if (!output.isEmpty()) return ItemStack.EMPTY; output = stack.copyWithCount(1); }
            else if (stack.getItem() instanceof DyeItem found) { if (dye != null) return ItemStack.EMPTY; dye = found; }
            else if (!stack.isEmpty()) return ItemStack.EMPTY;
        }
        if (output.isEmpty() || dye == null) return ItemStack.EMPTY;
        float[] rgb = dye.getColor().getColorComponents();
        item.setColor(output, (int)(rgb[0]*255)<<16 | (int)(rgb[1]*255)<<8 | (int)(rgb[2]*255));
        return output;
    }
    @Override public boolean fits(int width, int height) { return width * height >= 2; }
    @Override public RecipeSerializer<?> getSerializer() { return serializer.get(); }
}
