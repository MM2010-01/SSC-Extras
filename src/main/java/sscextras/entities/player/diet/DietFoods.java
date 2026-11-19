package sscextras.entities.player.diet;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.recipe.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.world.World;

/** Food identity and recipe-derived raw/cooked pairs, shared by digestion and the trashcan. */
public final class DietFoods {
    public static final TagKey<Item> FORAGE = TagKey.of(RegistryKeys.ITEM, DietConditioning.id("herbivore_forage"));
    private static final TagKey<Item> NATIVE_RAW_MEAT = TagKey.of(RegistryKeys.ITEM,
            new net.minecraft.util.Identifier("shape-shifter-curse", "raw_meat"));
    private static final FoodComponent ROUGHAGE = new FoodComponent.Builder().hunger(1).saturationModifier(0).build();
    private DietFoods() { }
    public static boolean rough(ItemStack stack) { return stack.isIn(FORAGE) || stack.isOf(Items.BONE); }
    public static FoodComponent extra(PlayerEntity player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) return null;
        var diet = NativeDiet.view(player);
        if (diet.locked()) return null;
        return diet.step() == -3 && stack.isIn(FORAGE) || diet.step() == 3 && diet.scavenger() && stack.isOf(Items.BONE) ? ROUGHAGE : null;
    }
    public static ItemStack cooked(World world, ItemStack raw) {
        if (raw.isEmpty() || !meat(raw)) return ItemStack.EMPTY;
        var input = new SimpleInventory(raw.copyWithCount(1));
        var smoked = world.getRecipeManager().getFirstMatch(RecipeType.SMOKING, input, world);
        ItemStack result = smoked.isPresent() ? smoked.get().getOutput(world.getRegistryManager()) : ItemStack.EMPTY;
        if (result.isEmpty()) {
            var smelted = world.getRecipeManager().getFirstMatch(RecipeType.SMELTING, input, world);
            if (smelted.isPresent()) result = smelted.get().getOutput(world.getRegistryManager());
        }
        return !result.isEmpty() && result.isFood() && meat(result) && !result.isOf(raw.getItem()) ? result : ItemStack.EMPTY;
    }
    public static boolean meat(ItemStack stack) {
        var food = stack.getItem().getFoodComponent();
        return stack.isIn(DietConditioning.MEAT) || taggedRaw(stack) || food != null && food.isMeat();
    }
    public static boolean taggedRaw(ItemStack stack) { return stack.isIn(NATIVE_RAW_MEAT); }
    public static boolean raw(World world, ItemStack stack) {
        return !stack.isIn(DietConditioning.ROTTEN) && (taggedRaw(stack) || !cooked(world, stack).isEmpty());
    }
}
