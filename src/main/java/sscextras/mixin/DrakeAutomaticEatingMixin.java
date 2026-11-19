package sscextras.mixin;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.events.drakes.DrakeFeralization;

@Mixin(MinecraftClient.class)
public abstract class DrakeAutomaticEatingMixin {
    @WrapWithCondition(method = "handleInputEvents", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerInteractionManager;stopUsingItem(Lnet/minecraft/entity/player/PlayerEntity;)V"))
    private boolean sscExtras$finishAutomaticMeal(ClientPlayerInteractionManager manager, PlayerEntity player) {
        return !((DrakeFeralization.controlled(player) || DrakeFeralization.wantsHeldFood(player)) && DrakeFeralization.edible(player, player.getActiveItem()))
                && (player.getActiveHand() != Hand.MAIN_HAND || !EarthenDrake.wantsMouthMeat(player));
    }
}
