package sscextras.items.collar;

import com.google.gson.JsonObject;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SmithingRecipe;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

/** Native smithing transaction: empty template, cursed/Binding item, one unused key. */
public final class EquipmentCleansingRecipe implements SmithingRecipe {
    public static final RecipeSerializer<EquipmentCleansingRecipe> SERIALIZER = new RecipeSerializer<>() {
        @Override public EquipmentCleansingRecipe read(Identifier id, JsonObject json) { return new EquipmentCleansingRecipe(id); }
        @Override public EquipmentCleansingRecipe read(Identifier id, PacketByteBuf buffer) { return new EquipmentCleansingRecipe(id); }
        @Override public void write(PacketByteBuf buffer, EquipmentCleansingRecipe recipe) { }
    };
    private final Identifier id;
    public EquipmentCleansingRecipe(Identifier id) { this.id = id; }
    @Override public Identifier getId() { return id; }
    @Override public RecipeSerializer<?> getSerializer() { return SERIALIZER; }
    @Override public boolean testTemplate(ItemStack stack) { return stack.isEmpty(); }
    @Override public boolean testBase(ItemStack stack) {
        return CleansedEquipment.eligible(stack) && !CleansedEquipment.isCleansed(stack)
                || CleansedEquipment.hasBinding(stack);
    }
    @Override public boolean testAddition(ItemStack stack) {
        return stack.isOf(Collars.CLEANSING_KEY) && stack.getDamage() == 0;
    }
    @Override public boolean matches(Inventory inventory, World world) {
        return inventory.size() == 3 && testTemplate(inventory.getStack(0))
                && testBase(inventory.getStack(1)) && testAddition(inventory.getStack(2));
    }
    @Override public ItemStack craft(Inventory inventory, DynamicRegistryManager registries) {
        if (!matches(inventory, null)) return ItemStack.EMPTY;
        var result = inventory.getStack(1).copyWithCount(1);
        if (CleansedEquipment.eligible(result)) CleansedEquipment.cleanse(result);
        else CleansedEquipment.binding(result, false);
        return result;
    }
    @Override public ItemStack getOutput(DynamicRegistryManager registries) { return ItemStack.EMPTY; }
    @Override public boolean isIgnoredInRecipeBook() { return true; }
    @Override public boolean isEmpty() { return false; }
}
