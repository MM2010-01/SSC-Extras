package sscextras.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.diet.DietConditioning;

/** Guard outside item-specific effects/remainders as well as native PlayerEntity.eatFood. */
@Mixin(value = ItemStack.class, priority = 1100)
public abstract class DietItemMixin {
    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void sscExtras$dietUse(World world, PlayerEntity player, Hand hand, CallbackInfoReturnable<TypedActionResult<ItemStack>> cir) {
        var stack = (ItemStack)(Object)this;
        if (!DietConditioning.allow(player, stack)) cir.setReturnValue(TypedActionResult.fail(stack));
    }
    @Inject(method = "finishUsing", at = @At("HEAD"), cancellable = true)
    private void sscExtras$dietFinish(World world, LivingEntity user, CallbackInfoReturnable<ItemStack> cir) {
        var stack = (ItemStack)(Object)this;
        if (user instanceof PlayerEntity player && !DietConditioning.allow(player, stack)) cir.setReturnValue(stack);
    }
}
