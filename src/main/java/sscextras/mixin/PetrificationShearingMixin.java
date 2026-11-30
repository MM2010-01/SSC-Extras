package sscextras.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.MooshroomEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.SnowGolemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.petrification.Petrification;

@Mixin({SheepEntity.class, MooshroomEntity.class, SnowGolemEntity.class})
public abstract class PetrificationShearingMixin {
    // Hand shears and dispenser shears both consult the creature's native eligibility.
    @Inject(method = "isShearable()Z", at = @At("HEAD"), cancellable = true)
    private void petrificationNoShearing(CallbackInfoReturnable<Boolean> result) {
        if (Petrification.stone((LivingEntity)(Object)this)) result.setReturnValue(false);
    }
}
