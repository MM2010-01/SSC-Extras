package sscextras.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.network.packet.s2c.play.EntityPassengersSetS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.drakes.*;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.events.drakes.DrakeLeashing;
import sscextras.items.drakes.RiderChestInventory;

@Mixin(Entity.class)
public abstract class DrakeRidingEntityMixin implements DrakeRiding.State {
    @Inject(method = "changeLookDirection", at = @At("HEAD"), cancellable = true)
    private void sscExtras$feralLook(double x, double y, CallbackInfo ci) {
        if ((Object)this instanceof PlayerEntity player && DrakeFeralization.controlled(player)
                && !sscextras.entities.player.PlayerControl.freeLook(player)) ci.cancel();
    }
    @Inject(method = "isLogicalSideForUpdatingMovement", at = @At("HEAD"), cancellable = true)
    private void sscExtras$feralMovementOwner(CallbackInfoReturnable<Boolean> cir) {
        if ((Object)this instanceof PlayerEntity player && DrakeFeralization.controlled(player))
            cir.setReturnValue(!player.getWorld().isClient);
    }
    @Unique private DrakeRiding.Input sscExtras$riderInput;
    @Unique private RiderChestInventory sscExtras$chest;
    @Unique private boolean sscExtras$syncPassengers;
    @Unique private net.minecraft.entity.mob.PillagerEntity sscExtras$battleRider;
    @Unique private long sscExtras$nextPatrol;
    @Unique private MountRideSession sscExtras$rideSession;
    @Unique private sscextras.entities.player.PlayerStance.Request sscExtras$morphSeat;
    public MountRideSession sscExtras$rideSession() { return sscExtras$rideSession; }
    public void sscExtras$rideSession(MountRideSession session) { sscExtras$rideSession = session; }
    public long sscExtras$nextPatrol() { return sscExtras$nextPatrol; }
    public void sscExtras$nextPatrol(long tick) { sscExtras$nextPatrol = tick; }
    public DrakeRiding.Input sscExtras$getRiderInput() { return sscExtras$riderInput; }
    public void sscExtras$setRiderInput(DrakeRiding.Input input) { sscExtras$riderInput = input; }
    public RiderChestInventory sscExtras$getChest() { return sscExtras$chest; }
    public void sscExtras$setChest(RiderChestInventory inventory) { sscExtras$chest = inventory; }
    public boolean sscExtras$tracksDrakePassenger() { return sscExtras$syncPassengers; }
    public net.minecraft.entity.mob.PillagerEntity sscExtras$battleRider() { return sscExtras$battleRider; }
    public void sscExtras$battleRider(net.minecraft.entity.mob.PillagerEntity id) { sscExtras$battleRider = id; }

    public void sscExtras$refreshMountStance() {
        if ((Object)this instanceof ServerPlayerEntity player) {
            if (sscextras.entities.player.bodymorph.MoldedDrake.active(player) && player.hasPassengers()) {
                if (sscExtras$morphSeat == null || !sscExtras$morphSeat.active())
                    sscExtras$morphSeat = sscextras.entities.player.PlayerStance.request(player, EarthenDrake.id("morph_mount"),
                            sscextras.entities.player.PlayerStance.Stance.QUADRUPEDAL);
            } else if (sscExtras$morphSeat != null) {
                sscExtras$morphSeat.close(); sscExtras$morphSeat = null;
            }
        }
    }

    @Inject(method = {"addPassenger", "removePassenger"}, at = @At("TAIL"))
    private void sscExtras$syncOwnerPassenger(Entity passenger, CallbackInfo ci) {
        sscExtras$refreshMountStance();
        if ((Object)this instanceof ServerPlayerEntity player) MountRideSession.sample(player);
        if (passenger instanceof net.minecraft.entity.mob.PillagerEntity && (Object)this instanceof net.minecraft.entity.LivingEntity living
                && !living.hasPassenger(passenger)) living.setSprinting(false);
        if ((Object)this instanceof ServerPlayerEntity owner && (sscExtras$syncPassengers || DrakeEquipment.canRide(owner)
                || DrakeRiding.canCarryMob(owner))) {
            if (passenger instanceof net.minecraft.entity.mob.PillagerEntity && owner.hasPassenger(passenger))
                DrakeLeashing.detach(owner, false);
            // Vanilla sends passenger changes to observers, excluding the mounted player's own client.
            owner.networkHandler.sendPacket(new EntityPassengersSetS2CPacket(owner));
            sscExtras$syncPassengers = owner.hasPassengers();
            sscExtras$riderInput = null;
            if (EarthenDrake.stage(owner) == 2)
                io.github.apace100.apoli.component.PowerHolderComponent.getPowers(owner, DrakeBodyPower.class)
                        .forEach(DrakeBodyPower::refreshSize);
        }
    }

    @Inject(method = "canAddPassenger", at = @At("HEAD"), cancellable = true)
    private void sscExtras$drakePassenger(Entity passenger, CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity)(Object)this;
        if (self instanceof PlayerEntity player && (DrakeEquipment.canRide(self) || DrakeRiding.canCarryMob(player)))
            cir.setReturnValue(DrakeRiding.accepts(player, passenger) && !self.hasPassengers() && !self.hasVehicle());
    }

    @Inject(method = "getMountedHeightOffset", at = @At("HEAD"), cancellable = true)
    private void sscExtras$saddleHeight(CallbackInfoReturnable<Double> cir) {
        Entity self = (Entity)(Object)this;
        if (self instanceof PlayerEntity player && EarthenDrake.stage(player) == 3) cir.setReturnValue(1.15);
        else if (self instanceof PlayerEntity player && EarthenDrake.stage(player) == 2 && self.hasPassengers()) cir.setReturnValue(.95);
        else if (self instanceof PlayerEntity player && (DrakeRiding.mountForm(player) || DrakeRiding.quadruped(player)) && self.hasPassengers())
            cir.setReturnValue(DrakeRiding.seatHeight(player));
    }
}
