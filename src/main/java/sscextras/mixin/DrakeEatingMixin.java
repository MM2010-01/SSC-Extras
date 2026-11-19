package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.onixary.shapeShifterCurseFabric.util.CustomEdibleUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.entities.drakes.EarthenDrake;

@Mixin(LivingEntity.class)
public abstract class DrakeEatingMixin {
    @ModifyExpressionValue(method = "setCurrentHand",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;getMaxUseTime()I"))
    private int sscExtras$startEating(int original, Hand hand) {
        if (!((Object)this instanceof PlayerEntity player)) return original;
        // Forge computes duration before assigning activeItemStack. Use the requested hand.
        var stack = player.getStackInHand(hand);
        var food = CustomEdibleUtils.getPowerFoodComponent(player, stack);
        if (food != null) original = food.isSnack() ? 16 : 32;
        return EarthenDrake.eatingDuration(player, stack, original);
    }

    @ModifyExpressionValue(method = "onTrackedDataSet",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;getMaxUseTime()I"))
    private int sscExtras$eatFaster(int original) {
        var entity = (LivingEntity)(Object)this;
        return entity instanceof PlayerEntity player ? EarthenDrake.eatingDuration(player, entity.getActiveItem(), original) : original;
    }
}
