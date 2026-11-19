package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.cursed_moon.CursedMoon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.events.drakes.DrakeSoulbinding;

@Mixin(value = CursedMoon.class, remap = false)
public abstract class DrakeSoulboundMoonMixin {
    // Native moon events are post-action notifications and cannot veto the transformation.
    @Inject(method = {"applyStartCursedMoonEffect", "applyEndCursedMoonEffect"}, at = @At("HEAD"), cancellable = true)
    private static void sscExtras$protectSoulboundForm(World world, PlayerEntity player, CallbackInfo ci) {
        if (DrakeSoulbinding.bound(player) || sscextras.entities.player.bodymorph.MoldedDrake.complete(player)) ci.cancel();
    }
}
