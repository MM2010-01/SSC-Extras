package sscextras.entities.player.diet;

import io.github.apace100.apoli.component.PowerHolderComponent;
import io.github.apace100.apoli.power.ModifyFoodPower;
import io.github.apace100.apoli.util.modifier.ModifierUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.onixary.shapeShifterCurseFabric.util.CustomEdibleUtils;
import sscextras.entities.guardian.RuneboundGuardian;

/** Hunger points and total saturation points; one calculation for real meals and player-local previews. */
public final class DietNutrition {
    public record Values(double hunger, double saturation) { }
    private DietNutrition() { }
    public static Values adjust(PlayerEntity player, ItemStack stack, double hunger, double saturation) {
        if (stack == null) return new Values(hunger, saturation);
        if (DietConditioning.exempt(stack)) return new Values(hunger, saturation);
        var diet = NativeDiet.view(player);
        if (diet.locked()) return new Values(hunger, saturation);
        if (DietFoods.extra(player, stack) != null) return new Values(1, 0);
        int level = Math.max(0, diet.step());
        if (level > 0 && diet.scavenger() && DietConditioning.classify(player, stack) == DietConditioning.Food.ROTTEN) {
            // All rotten foods receive flat gains in place of the percentage bonus.
            return new Values(hunger + level, saturation + level * 1.5);
        }
        double scale = DietConditioning.multiplier(player, stack);
        return new Values(hunger * scale, saturation * scale);
    }
    public static Values preview(PlayerEntity player, ItemStack stack) {
        if (DietConditioning.blocks(player, stack)) return new Values(0, 0);
        var base = nativeValues(player, stack);
        return adjust(player, stack, base.hunger(), base.saturation());
    }
    private static Values nativeValues(PlayerEntity player, ItemStack stack) {
        var custom = CustomEdibleUtils.getPowerFoodComponent(player, stack);
        var food = custom != null ? custom : stack.getItem().getFoodComponent();
        if (food == null) return new Values(0, 0);
        if (custom != null) return new Values(food.getHunger(), food.getHunger() * food.getSaturationModifier() * 2d);
        int guardian = RuneboundGuardian.stage(player);
        if (guardian >= 2) return new Values(0, 0);
        if (guardian == 1) return new Values((int)(RuneboundGuardian.state(player).foodRemainder + food.getHunger() * .5), food.getHunger() * food.getSaturationModifier());
        var powers = PowerHolderComponent.getPowers(player, ModifyFoodPower.class).stream()
                .filter(power -> power.doesApply(stack)).toList();
        int hunger = (int)ModifierUtil.applyModifiers(player, powers.stream().flatMap(p -> p.getFoodModifiers().stream()).toList(), food.getHunger());
        double modifier = ModifierUtil.applyModifiers(player, powers.stream().flatMap(p -> p.getSaturationModifiers().stream()).toList(), food.getSaturationModifier());
        return new Values(hunger, hunger * modifier * 2);
    }
    /** Only the meal's own Hunger effect changes; existing Hunger from other sources is untouched. */
    public static double hungerEffectScale(PlayerEntity player, ItemStack stack) {
        var diet = NativeDiet.view(player); int level = diet.step();
        if (diet.locked() || level <= 0) return 1;
        boolean applies = diet.scavenger() ? DietConditioning.classify(player, stack) == DietConditioning.Food.ROTTEN
                : DietFoods.raw(player.getWorld(), stack);
        return !applies ? 1 : level == 1 ? .3 : level == 2 ? .1 : 0;
    }
}
