package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.player.HungerManager;
import org.spongepowered.asm.mixin.Mixin;
import sscextras.diet.DietMeal;

@Mixin(HungerManager.class)
public abstract class DietHungerMixin {
    @WrapMethod(method = "add")
    private void sscExtras$dietNutrition(int food, float saturationModifier, Operation<Void> original) {
        var hunger = (HungerManager)(Object)this; var meal = DietMeal.current(hunger);
        if (meal == null || food <= 0) { original.call(food, saturationModifier); return; }
        float saturation = hunger.getSaturationLevel();
        original.call(meal.nutrition(food), 0f);
        // Scale the nutrition once, not both hunger and its saturation coefficient (which would square it).
        hunger.setSaturationLevel(Math.min(hunger.getFoodLevel(), saturation + (float)(food * saturationModifier * 2 * meal.multiplier())));
    }
}
