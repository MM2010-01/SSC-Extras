package sscextras.mixin;

import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.petrification.Petrification;

@Mixin(ServerPlayNetworkHandler.class)
public abstract class PetrificationNetworkMixin {
    @Shadow public ServerPlayerEntity player;
    @Inject(method = {"onClickSlot", "onCreativeInventoryAction", "onPickFromInventory", "onUpdateSelectedSlot"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), cancellable = true)
    private void petrificationNoInventoryActions(CallbackInfo ci) {
        if (!Petrification.frozen(player)) return;
        player.clearActiveItem();
        player.currentScreenHandler.syncState();
        player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.UpdateSelectedSlotS2CPacket(player.getInventory().selectedSlot));
        ci.cancel();
    }
    @Inject(method = "onPlayerInteractItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerPlayNetworkHandler;updateSequence(I)V", shift = At.Shift.AFTER), cancellable = true)
    private void petrificationNoItemUse(CallbackInfo ci) {
        petrificationNoInventoryActions(ci);
    }
    @Inject(method = "onPlayerInteractBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerPlayNetworkHandler;updateSequence(I)V", shift = At.Shift.AFTER), cancellable = true)
    private void petrificationNoBlockUse(CallbackInfo ci) {
        if (sscextras.entities.petrification.StatueBodies.locked(player)) ci.cancel();
    }
    @Inject(method = {"onPlayerInput", "onClientCommand", "onUpdatePlayerAbilities", "onHandSwing", "onPlayerInteractEntity"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), cancellable = true)
    private void petrificationStatue(CallbackInfo ci) {
        if (sscextras.entities.petrification.StatueBodies.locked(player)) ci.cancel();
    }
    @Inject(method = "onPlayerMove", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), cancellable = true)
    private void petrificationStill(CallbackInfo ci) {
        if (sscextras.entities.petrification.StatueBodies.locked(player) && !sscextras.entities.petrification.StatueBodies.falls(player)) ci.cancel();
    }
    @ModifyVariable(method = "onPlayerMove", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), argsOnly = true)
    private net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket petrificationFalling(net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket packet) {
        return sscextras.entities.petrification.StatueBodies.falls(player) ? new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.PositionAndOnGround(
                player.getX(), Math.min(player.getY(), packet.getY(player.getY())), player.getZ(), packet.isOnGround()) : packet;
    }
    @Inject(method = "onPlayerAction", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), cancellable = true)
    private void petrificationNoMining(net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket packet, CallbackInfo ci) {
        if (!sscextras.entities.petrification.StatueBodies.locked(player)) return;
        if (Petrification.frozen(player)) player.clearActiveItem();
        else if (packet.getAction() == net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action.RELEASE_USE_ITEM) return;
        switch (packet.getAction()) {
            case START_DESTROY_BLOCK, ABORT_DESTROY_BLOCK, STOP_DESTROY_BLOCK -> player.networkHandler.updateSequence(packet.getSequence());
            default -> { }
        }
        ci.cancel();
    }
    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerPlayerEntity;playerTick()V", shift = At.Shift.AFTER))
    private void petrificationSyncPosition(CallbackInfo ci) {
        if (sscextras.entities.petrification.StatueBodies.locked(player)) ((ServerPlayNetworkHandler)(Object)this).syncWithPlayerPosition();
    }
}
