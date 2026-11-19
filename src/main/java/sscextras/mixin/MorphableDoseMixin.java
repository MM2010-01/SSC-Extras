package sscextras.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sscextras.entities.player.bodymorph.MorphTraining;

/** Bottles, splash, lingering clouds and other native applications share the same dose policy. */
@Mixin(LivingEntity.class)
public abstract class MorphableDoseMixin {
    @ModifyVariable(method = "addStatusEffect(Lnet/minecraft/entity/effect/StatusEffectInstance;Lnet/minecraft/entity/Entity;)Z",
            at = @At("HEAD"), argsOnly = true)
    private StatusEffectInstance sscExtras$morphableDose(StatusEffectInstance effect) {
        return MorphTraining.dose((LivingEntity)(Object)this, effect);
    }
}
