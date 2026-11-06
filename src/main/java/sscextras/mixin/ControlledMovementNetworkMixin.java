package sscextras.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.client.ControlledMovement;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class ControlledMovementNetworkMixin {
    @Shadow private MinecraftClient client;

    @Inject(method = "onPlayerPositionLook", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/util/thread/ThreadExecutor;)V",
            shift = At.Shift.AFTER))
    private void sscExtras$realTeleport(CallbackInfo ci) {
        if (client.player != null) ((ControlledMovement.State)client.player).sscExtras$clearControlTarget();
    }
}
