package sscextras.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.events.drakes.DrakeFeralization;

@Mixin(LivingEntity.class)
public abstract class DrakeFeralUseMixin {
    @Inject(method = "onTrackedDataSet", at = @At("TAIL"))
    private void sscExtras$feralSize(net.minecraft.entity.data.TrackedData<?> data, CallbackInfo ci) {
        if ((Object)this instanceof PlayerEntity player) {
            ((DrakeFeralization.State)player).sscExtras$refreshFeralDimensions(data);
            ((sscextras.entities.player.bodymorph.BodyMorphState.Owner)player).sscExtras$refreshMorphDimensions(data);
        }
    }

    @Inject(method = "setCurrentHand", at = @At("HEAD"), cancellable = true)
    private void sscExtras$onlyEatFood(Hand hand, CallbackInfo ci) {
        if ((Object)this instanceof PlayerEntity player && (sscextras.events.drakes.DrakeSoulbinding.restrained(player)
                || !sscextras.entities.player.diet.DietConditioning.allow(player, player.getStackInHand(hand))
                || sscextras.entities.player.PlayerMouth.preventsUse(player, player.getStackInHand(hand))
                || hand == Hand.OFF_HAND && sscextras.items.trainer.QuadrupedalTrainer.mouth(player)
                || !sscextras.items.drakes.DrakeShoes.canUse(player, hand)
                || !sscextras.entities.player.PlayerMind.enabled(player) && DrakeFeralization.itemsRestricted(player)
                    && !DrakeFeralization.edible(player, player.getStackInHand(hand))
                || !sscextras.entities.player.PlayerMind.allow(player, sscextras.entities.player.MentalContext.item(
                    sscextras.entities.player.MentalContext.Action.USE, player.getStackInHand(hand))))) ci.cancel();
    }
}
