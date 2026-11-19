package sscextras.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.DamageTypeTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sscextras.entities.player.bodymorph.Claws;
import sscextras.entities.player.bodymorph.PawPads;

/** Read current anatomy at the native hit; no extra attributes or persistent defense state. */
@Mixin(LivingEntity.class)
public abstract class BodyMorphDefenseMixin {
    @ModifyVariable(method = "takeKnockback", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double bodyMorphKnockback(double strength) {
        return (Object)this instanceof PlayerEntity player
                ? strength * (1 - Claws.knockbackReduction(player) - PawPads.knockbackReduction(player)) : strength;
    }

    @ModifyVariable(method = "damage", at = @At("HEAD"), argsOnly = true)
    private float bodyMorphFallDamage(float amount, DamageSource source, float originalAmount) {
        return (Object)this instanceof PlayerEntity player && source.isIn(DamageTypeTags.IS_FALL)
                ? amount * (1 - PawPads.fallReduction(player)) : amount;
    }
}
