package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.guardian.*;
import sscextras.items.guardian.GuardianEquipment;

@Mixin(ServerPlayNetworkHandler.class)
public abstract class GuardianNetworkMixin {
    @Shadow public ServerPlayerEntity player;
    @WrapOperation(method = "onCreativeInventoryAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/screen/slot/Slot;setStack(Lnet/minecraft/item/ItemStack;)V"))
    private void sscExtras$creativeCore(Slot slot, ItemStack replacement, Operation<Void> original) {
        var before = slot.getStack();
        original.call(slot, replacement);
        if (before.hasNbt()) CreativeCoreRemoval.replaced(player, before, slot.getStack());
    }
    @Inject(method = "onPlayerMove", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), cancellable = true)
    private void sscExtras$cuffsBoundary(net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket packet, CallbackInfo ci) {
        var next = new net.minecraft.util.math.Vec3d(packet.getX(player.getX()), packet.getY(player.getY()), packet.getZ(player.getZ()));
        boolean outside = packet.changesPosition() ? GuardianEquipment.blocksMovement(player, player.getWorld().getRegistryKey(), next)
                : GuardianEquipment.outside(player, player.getWorld().getRegistryKey(), next);
        if (packet.changesPosition()) sscextras.events.farm.FarmDiscipline.movement(player, next, outside);
        if (outside) {
            player.networkHandler.requestTeleport(player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
            ci.cancel();
        }
    }
    @Inject(method = "onPlayerMove",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), cancellable = true)
    private void sscExtras$guardianEscortLook(net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket packet, CallbackInfo ci) {
        var state = RuneboundGuardian.state(player);
        if (!GuardianCombat.locked(player) && !state.protecting) return;
        if (state.ritualTicks == 1 && state.ritualGuideId != 0 && packet.changesLook()) {
            float yaw = packet.getYaw(player.getYaw()), pitch = packet.getPitch(player.getPitch());
            if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
                player.setYaw(net.minecraft.util.math.MathHelper.wrapDegrees(yaw));
                player.setHeadYaw(player.getYaw());
                player.setPitch(net.minecraft.util.math.MathHelper.clamp(pitch, -90, 90));
            }
        }
        ci.cancel();
    }
    @Inject(method = {"onPlayerInput", "onClientCommand", "onSpectatorTeleport", "onUpdatePlayerAbilities"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), cancellable = true)
    private void sscExtras$guardianControlsMovement(CallbackInfo ci) {
        if (GuardianCombat.locked(player) || RuneboundGuardian.state(player).protecting) ci.cancel();
    }
    @Inject(method = {"onPlayerAction", "onPlayerInteractBlock", "onPlayerInteractItem", "onPlayerInteractEntity", "onClickSlot", "onHandSwing"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/server/world/ServerWorld;)V", shift = At.Shift.AFTER), cancellable = true)
    private void sscExtras$coreCannotUseBody(CallbackInfo ci) {
        if (GuardianCombat.locked(player)) { player.currentScreenHandler.syncState(); ci.cancel(); }
    }
    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerPlayerEntity;playerTick()V", shift = At.Shift.AFTER))
    private void sscExtras$guardianPosition(CallbackInfo ci) {
        if (RuneboundGuardian.state(player).protecting || GuardianCombat.locked(player)) ((ServerPlayNetworkHandler)(Object)this).syncWithPlayerPosition();
    }
}
