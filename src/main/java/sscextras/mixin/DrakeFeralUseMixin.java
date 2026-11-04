package sscextras.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.drake.DrakeFeralization;

@Mixin(LivingEntity.class)
public abstract class DrakeFeralUseMixin {
    @Inject(method = "onTrackedDataSet", at = @At("TAIL"))
    private void sscExtras$feralSize(net.minecraft.entity.data.TrackedData<?> data, CallbackInfo ci) {
        if ((Object)this instanceof PlayerEntity player) {
            ((DrakeFeralization.State)player).sscExtras$refreshFeralDimensions(data);
            ((sscextras.bodymorph.BodyMorphState.Owner)player).sscExtras$refreshMorphDimensions(data);
        }
    }

    @Inject(method = "setCurrentHand", at = @At("HEAD"), cancellable = true)
    private void sscExtras$onlyEatFood(Hand hand, CallbackInfo ci) {
        if ((Object)this instanceof PlayerEntity player && (sscextras.drake.DrakeSoulbinding.restrained(player)
                || !sscextras.diet.DietConditioning.allow(player, player.getStackInHand(hand))
                || sscextras.player.PlayerMouth.preventsUse(player, player.getStackInHand(hand))
                || hand == Hand.OFF_HAND && sscextras.trainer.QuadrupedalTrainer.mouth(player)
                || !sscextras.drake.DrakeShoes.canUse(player, hand)
                || !sscextras.player.PlayerMind.enabled(player) && DrakeFeralization.itemsRestricted(player)
                    && !DrakeFeralization.edible(player, player.getStackInHand(hand))
                || !sscextras.player.PlayerMind.allow(player, sscextras.player.MentalContext.item(
                    sscextras.player.MentalContext.Action.USE, player.getStackInHand(hand))))) ci.cancel();
    }
}
