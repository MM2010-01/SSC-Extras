package sscextras.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.status_effects.BaseTransformativeStatusEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.bodymorph.MoldedDrake;

/** Also covers direct status applications outside SSC's ordinary potion/effect manager. */
@Mixin(LivingEntity.class)
public abstract class MoldedDrakeStatusMixin {
    @Inject(method = "canHaveStatusEffect", at = @At("HEAD"), cancellable = true)
    private void moldedDrakeProtection(StatusEffectInstance effect, CallbackInfoReturnable<Boolean> cir) {
        if (effect.getEffectType() instanceof BaseTransformativeStatusEffect
                && (Object)this instanceof PlayerEntity player && MoldedDrake.complete(player)) cir.setReturnValue(false);
    }
}
