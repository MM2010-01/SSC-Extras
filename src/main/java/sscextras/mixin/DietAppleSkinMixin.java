package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.GameRules;
import net.onixary.shapeShifterCurseFabric.util.CustomEdibleUtils;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.Group;
import squeek.appleskin.api.food.FoodValues;
import sscextras.entities.player.diet.*;

/** Optional client display: query the viewer, including native SSC custom foods. */
@Pseudo
@Mixin(targets = "squeek.appleskin.helpers.FoodHelper", remap = false)
public abstract class DietAppleSkinMixin {
    @WrapMethod(method = "getModifiedFoodValues", remap = false)
    private static FoodValues sscExtras$values(ItemStack stack, PlayerEntity player, Operation<FoodValues> original) {
        if (player == null) return original.call(stack, player);
        var values = DietNutrition.preview(player, stack);
        int hunger = DietState.get(player).previewNutrition(values.hunger());
        return new sscextras.client.DietFoodValues(hunger, (float)values.saturation());
    }
    @Group(name = "dietEdible", min = 1, max = 1)
    @WrapMethod(method = "isFood(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/player/PlayerEntity;)Z", remap = true, require = 0)
    private static boolean sscExtras$edible(ItemStack stack, PlayerEntity player, Operation<Boolean> original) {
        return player != null && CustomEdibleUtils.getPowerFoodComponent(player, stack) != null || original.call(stack, player);
    }
    @WrapMethod(method = "canConsume", remap = false)
    private static boolean sscExtras$allowed(ItemStack stack, PlayerEntity player, Operation<Boolean> original) {
        if (player == null) return original.call(stack, player);
        if (DietConditioning.blocks(player, stack)) return false;
        var custom = CustomEdibleUtils.getPowerFoodComponent(player, stack);
        return custom != null ? player.canConsume(custom.isAlwaysEdible()) : original.call(stack, player);
    }
    @Group(name = "dietBase", min = 1, max = 1)
    @WrapMethod(method = "getDefaultFoodValues(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/player/PlayerEntity;)Lsqueek/appleskin/api/food/FoodValues;", remap = true, require = 0)
    private static FoodValues sscExtras$base(ItemStack stack, PlayerEntity player, Operation<FoodValues> original) {
        var custom = player == null ? null : CustomEdibleUtils.getPowerFoodComponent(player, stack);
        return custom == null ? original.call(stack, player) : new FoodValues(custom.getHunger(), custom.getSaturationModifier());
    }
    @Group(name = "dietEffects", min = 1, max = 1)
    @WrapMethod(method = "isRotten(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/player/PlayerEntity;)Z", remap = true, require = 0)
    private static boolean sscExtras$effects(ItemStack stack, PlayerEntity player, Operation<Boolean> original) {
        var custom = player == null ? null : CustomEdibleUtils.getPowerFoodComponent(player, stack);
        if (custom == null) return original.call(stack, player);
        return sscExtras$harmful(custom);
    }
    // Fabric's identity/base helpers omit the player argument; these are client-only viewer queries.
    @Group(name = "dietEdible", min = 1, max = 1)
    @WrapMethod(method = "isFood(Lnet/minecraft/item/ItemStack;)Z", remap = true, require = 0)
    private static boolean sscExtras$fabricEdible(ItemStack stack, Operation<Boolean> original) {
        return CustomEdibleUtils.getPowerFoodComponent(net.minecraft.client.MinecraftClient.getInstance().player, stack) != null || original.call(stack);
    }
    @Group(name = "dietBase", min = 1, max = 1)
    @WrapMethod(method = "getDefaultFoodValues(Lnet/minecraft/item/ItemStack;)Lsqueek/appleskin/api/food/FoodValues;", remap = true, require = 0)
    private static FoodValues sscExtras$fabricBase(ItemStack stack, Operation<FoodValues> original) {
        var custom = CustomEdibleUtils.getPowerFoodComponent(net.minecraft.client.MinecraftClient.getInstance().player, stack);
        return custom == null ? original.call(stack) : new FoodValues(custom.getHunger(), custom.getSaturationModifier());
    }
    @Group(name = "dietEffects", min = 1, max = 1)
    @WrapMethod(method = "isRotten(Lnet/minecraft/item/ItemStack;)Z", remap = true, require = 0)
    private static boolean sscExtras$fabricEffects(ItemStack stack, Operation<Boolean> original) {
        var custom = CustomEdibleUtils.getPowerFoodComponent(net.minecraft.client.MinecraftClient.getInstance().player, stack);
        return custom == null ? original.call(stack) : sscExtras$harmful(custom);
    }
    @Unique private static boolean sscExtras$harmful(net.minecraft.item.FoodComponent food) {
        return food.getStatusEffects().stream().anyMatch(pair -> pair.getFirst() != null
                && pair.getFirst().getEffectType().getCategory() == StatusEffectCategory.HARMFUL);
    }
    @Shadow(remap = false) public static float getEstimatedHealthIncrement(int food, float saturation, float exhaustion) { throw new AssertionError(); }
    @WrapMethod(method = "getEstimatedHealthIncrement(Lnet/minecraft/item/ItemStack;Lsqueek/appleskin/api/food/FoodValues;Lnet/minecraft/entity/player/PlayerEntity;)F", remap = true)
    private static float sscExtras$customHealth(ItemStack stack, FoodValues values, PlayerEntity player, Operation<Float> original) {
        var custom = player == null ? null : CustomEdibleUtils.getPowerFoodComponent(player, stack);
        if (custom == null) return original.call(stack, values, player);
        if (!player.canFoodHeal()) return 0;
        var stats = player.getHungerManager();
        int food = Math.min(20, stats.getFoodLevel() + values.hunger);
        float health = food >= 18 && player.getWorld().getGameRules().getBoolean(GameRules.NATURAL_REGENERATION)
                ? getEstimatedHealthIncrement(food, Math.min(food, stats.getSaturationLevel() + values.getSaturationIncrement()), stats.getExhaustion()) : 0;
        for (var pair : custom.getStatusEffects()) {
            var effect = pair.getFirst();
            if (effect != null && effect.getEffectType() == StatusEffects.REGENERATION) {
                health += (float)Math.floor(effect.getDuration() / Math.max(50 >> effect.getAmplifier(), 1)); break;
            }
        }
        return health;
    }
}
