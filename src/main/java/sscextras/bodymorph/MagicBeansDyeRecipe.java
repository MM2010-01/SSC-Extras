package sscextras.bodymorph;

import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.*;
import net.minecraft.recipe.*;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

/** Exactly one bean and one dye; retain the original stack's name and other metadata. */
public final class MagicBeansDyeRecipe extends SpecialCraftingRecipe {
    public MagicBeansDyeRecipe(Identifier id, CraftingRecipeCategory category) { super(id, category); }
    @Override public boolean matches(RecipeInputInventory inventory, World world) {
        boolean bean = false, dye = false;
        for (int i = 0; i < inventory.size(); i++) {
            var stack = inventory.getStack(i); if (stack.isEmpty()) continue;
            if (stack.isOf(MagicBeans.ITEM) && !bean) bean = true;
            else if (stack.getItem() instanceof DyeItem && !dye) dye = true;
            else return false;
        }
        return bean && dye;
    }
    @Override public ItemStack craft(RecipeInputInventory inventory, DynamicRegistryManager registries) {
        ItemStack output = ItemStack.EMPTY; DyeItem dye = null;
        for (int i = 0; i < inventory.size(); i++) {
            var stack = inventory.getStack(i);
            if (stack.isOf(MagicBeans.ITEM)) output = stack.copyWithCount(1);
            else if (stack.getItem() instanceof DyeItem item) dye = item;
        }
        if (output.isEmpty() || dye == null) return ItemStack.EMPTY;
        float[] rgb = dye.getColor().getColorComponents();
        MagicBeans.ITEM.setColor(output, (int)(rgb[0]*255)<<16 | (int)(rgb[1]*255)<<8 | (int)(rgb[2]*255));
        return output;
    }
    @Override public boolean fits(int width, int height) { return width * height >= 2; }
    @Override public RecipeSerializer<?> getSerializer() { return MagicBeans.DYE_RECIPE; }
}
