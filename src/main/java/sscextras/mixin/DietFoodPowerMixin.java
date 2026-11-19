package sscextras.mixin;

import java.util.List;
import io.github.apace100.apoli.power.*;
import io.github.apace100.apoli.util.modifier.Modifier;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.diet.NativeDiet;

/** Leave the power active and its effects/actions intact; replace its nutrition restriction only. */
@Mixin(value = ModifyFoodPower.class, remap = false)
public abstract class DietFoodPowerMixin extends Power {
    protected DietFoodPowerMixin(PowerType<?> type, LivingEntity entity) { super(type, entity); }
    @Inject(method = {"getFoodModifiers", "getSaturationModifiers"}, at = @At("HEAD"), cancellable = true)
    private void sscExtras$learnedDiet(CallbackInfoReturnable<List<Modifier>> cir) {
        if (entity instanceof PlayerEntity player && NativeDiet.replaces(player, getType().getIdentifier()))
            cir.setReturnValue(List.of());
    }
}
