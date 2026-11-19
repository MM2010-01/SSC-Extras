package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.ITransformReason;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.bodymorph.MoldedDrake;

/** Native curse/catalyst selection stays on the completed body; explicit admin form changes still work. */
@Mixin(value = IForm.class, remap = false)
public interface MoldedDrakeProgressionMixin {
    @Inject(method = "_getNextForm", at = @At("HEAD"), cancellable = true)
    private void moldedDrakeProtection(PlayerEntity player, ITransformReason reason, CallbackInfoReturnable<IForm> cir) {
        if (((IForm)this).isPlayerForm(player) && MoldedDrake.complete(player)) cir.setReturnValue((IForm)this);
    }
}
