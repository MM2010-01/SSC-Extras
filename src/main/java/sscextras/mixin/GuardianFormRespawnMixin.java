package sscextras.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import net.onixary.shapeShifterCurseFabric.util.PlayerEventHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.guardian.RuneboundGuardian;

@Mixin(value = PlayerEventHandler.class, remap = false)
public abstract class GuardianFormRespawnMixin {
    @Inject(method = "copyFormData", at = @At("TAIL"))
    private static void sscExtras$coreDeathForm(ServerPlayerEntity oldPlayer, ServerPlayerEntity player, CallbackInfo ci) {
        if (!RuneboundGuardian.state(oldPlayer).coreDeath) return;
        // Keep the native ALWAYS_COPY data (including earned perks), then retire the destroyed body.
        sscextras.items.guardian.GuardianEquipment.resetDestroyedCoreForm(player);
        // GuardianEquipment applies the form after the native respawn packet has installed the new player.
    }

    @Inject(method = "copyTransformativeEffect", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$coreDeathCurse(ServerPlayerEntity oldPlayer, ServerPlayerEntity player, CallbackInfo ci) {
        if (RuneboundGuardian.state(oldPlayer).coreDeath) ci.cancel();
    }
}
