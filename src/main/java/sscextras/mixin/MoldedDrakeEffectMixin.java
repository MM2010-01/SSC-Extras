package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.bodymorph.MoldedDrake;

@Mixin(value = EffectManager.class, remap = false)
public abstract class MoldedDrakeEffectMixin {
    @Inject(method = "CanHaveTransformativeEffect", at = @At("HEAD"), cancellable = true)
    private static void moldedDrakeProtection(PlayerEntity player, IForm newForm, CallbackInfoReturnable<Boolean> cir) {
        if (MoldedDrake.complete(player)) cir.setReturnValue(false);
    }
}
