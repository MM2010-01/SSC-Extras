package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.entities.player.diet.DietNutrition;

@Mixin(LivingEntity.class)
public abstract class DietFoodEffectMixin {
    @WrapOperation(method = "applyFoodEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;addStatusEffect(Lnet/minecraft/entity/effect/StatusEffectInstance;)Z"))
    private boolean sscExtras$foodHunger(LivingEntity target, StatusEffectInstance effect, Operation<Boolean> original,
                                        ItemStack stack, World world, LivingEntity eater) {
        if (target instanceof PlayerEntity player && effect.getEffectType() == StatusEffects.HUNGER) {
            double scale = DietNutrition.hungerEffectScale(player, stack);
            if (scale == 0) return false;
            if (scale != 1) effect = new StatusEffectInstance(effect.getEffectType(), Math.max(1, (int)Math.round(effect.getDuration() * scale)),
                    effect.getAmplifier(), effect.isAmbient(), effect.shouldShowParticles(), effect.shouldShowIcon());
        }
        return original.call(target, effect);
    }
}
