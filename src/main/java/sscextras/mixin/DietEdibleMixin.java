package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.onixary.shapeShifterCurseFabric.util.CustomEdibleUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.diet.DietFoods;

/** Extend SSC's existing per-player custom-food query, preserving its cache and consumption hooks. */
@Mixin(value = CustomEdibleUtils.class, remap = false)
public abstract class DietEdibleMixin {
    @Inject(method = "getPowerFoodComponent", at = @At("RETURN"), cancellable = true)
    private static void sscExtras$roughFood(PlayerEntity player, ItemStack stack, CallbackInfoReturnable<FoodComponent> cir) {
        if (cir.getReturnValue() == null) {
            var extra = DietFoods.extra(player, stack);
            if (extra != null) cir.setReturnValue(extra);
        }
    }
}
