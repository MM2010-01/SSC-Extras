package sscextras.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import net.onixary.shapeShifterCurseFabric.status_effects.transformative_effects.TransformativeStatusInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.player.bodymorph.MoldedDrake;

/** Loaded or already-held native effect instances cannot activate after anatomy completion. */
@Mixin(value = TransformativeStatusInstance.class, remap = false)
public abstract class MoldedDrakeActivationMixin {
    @Inject(method = "ActiveEffect", at = @At("HEAD"), cancellable = true)
    private void moldedDrakeProtection(ServerPlayerEntity player, CallbackInfo ci) {
        if (MoldedDrake.complete(player)) ci.cancel();
    }
}
