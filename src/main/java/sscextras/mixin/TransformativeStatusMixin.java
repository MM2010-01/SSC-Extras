package sscextras.mixin;

import sscextras.entities.player.instinct.CreatureInstinct;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.status_effects.BaseTransformativeStatusEffect;
import net.onixary.shapeShifterCurseFabric.form_giving_custom_entity.ITMob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ITMob.class, remap = false)
public interface TransformativeStatusMixin {
    @Inject(method = "applyStatusByChance", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$replaceAttackStatus(float chance, PlayerEntity player,
                                                     BaseTransformativeStatusEffect effect, CallbackInfo ci) {
        // SSC 1.10 mobs call this from their successful-hit callbacks; bat contact is handled separately.
        CreatureInstinct.add(player, effect);
        ci.cancel();
    }
}
