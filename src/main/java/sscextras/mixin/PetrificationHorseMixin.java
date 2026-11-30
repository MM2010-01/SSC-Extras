package sscextras.mixin;

import net.minecraft.entity.passive.AbstractHorseEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.petrification.Petrification;

@Mixin(AbstractHorseEntity.class)
public abstract class PetrificationHorseMixin {
    // Horses override the living-entity check and can otherwise tick the bucking goal while unsaddled.
    @Inject(method = "isImmobile", at = @At("HEAD"), cancellable = true)
    private void petrificationHoldMount(CallbackInfoReturnable<Boolean> result) {
        if (Petrification.stone((AbstractHorseEntity)(Object)this)) result.setReturnValue(true);
    }
}
