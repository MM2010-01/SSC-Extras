package sscextras.mixin;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.GameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.guardian.GuardianCombat;
import sscextras.entities.guardian.RuneboundGuardian;

@Mixin(MinecraftClient.class)
public abstract class GuardianAttackMixin {
    // Held Use can otherwise reach Apoli with a spectator player and a still-playable interaction manager.
    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void sscExtras$noDetachedUse(CallbackInfo ci) {
        var client = (MinecraftClient)(Object)this;
        var player = client.player;
        if (player == null) return;
        var state = RuneboundGuardian.state(player);
        if (state.detached || state.coreId != null && player.isSpectator()
                && client.interactionManager.getCurrentGameMode() != GameMode.SPECTATOR) ci.cancel();
    }

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void sscExtras$overdriveAttack(CallbackInfoReturnable<Boolean> cir) {
        var client = (MinecraftClient)(Object)this;
        var player = client.player;
        if (player == null || player.isSpectator() || !GuardianCombat.overdriveClaws(player)
                || client.crosshairTarget == null || client.crosshairTarget.getType() == HitResult.Type.BLOCK) return;
        if (!GuardianCombat.locked(player) && !player.isUsingItem()) {
            ClientPlayNetworking.send(GuardianCombat.CLAW_SWIPE, PacketByteBufs.create());
            player.resetLastAttackedTicks();
        }
        cir.setReturnValue(false);
    }
}
