package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.data.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.player.bodymorph.*;
import sscextras.items.trainer.*;
import sscextras.items.morph.Stretchers;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.entities.player.training.TrainerState;

/** One ordered native save/load seam: shared anatomy first, then the legacy trainer migration. */
@Mixin(PlayerEntity.class)
public abstract class BodyMorphPlayerMixin implements BodyMorphState.Owner, TrainerState.Owner {
    @Unique private final BodyMorphState sscExtras$morph = new BodyMorphState();
    @Unique private final TrainerState sscExtras$trainer = new TrainerState((PlayerEntity)(Object)this);
    @Unique private boolean sscExtras$morphReady;
    @Unique private NbtCompound sscExtras$lastMorphSnapshot;
    @Unique private static final TrackedData<NbtCompound> BODY_MORPH = DataTracker.registerData(PlayerEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
    @Unique private static final TrackedData<Integer> TRAINER_QUAD = DataTracker.registerData(PlayerEntity.class, TrackedDataHandlerRegistry.INTEGER);
    @Unique private static final TrackedData<Integer> TRAINER_EQUIPMENT = DataTracker.registerData(PlayerEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public BodyMorphState sscExtras$bodyMorph() {
        var player = (PlayerEntity)(Object)this;
        if (sscExtras$morph != null && sscExtras$morphReady && player.getWorld().isClient) {
            var snapshot = player.getDataTracker().get(BODY_MORPH);
            if (snapshot != sscExtras$lastMorphSnapshot) {
                sscExtras$morph.readSnapshot(snapshot); sscExtras$lastMorphSnapshot = snapshot;
            }
        }
        return sscExtras$morph;
    }
    public void sscExtras$bodyMorphSnapshot(NbtCompound snapshot) {
        ((PlayerEntity)(Object)this).getDataTracker().set(BODY_MORPH, snapshot);
    }
    public void sscExtras$refreshMorphDimensions(TrackedData<?> data) {
        if (sscExtras$morph != null && sscExtras$morphReady && data == BODY_MORPH) ((PlayerEntity)(Object)this).calculateDimensions();
    }
    public TrainerState sscExtras$trainer() { return sscExtras$trainer; }
    public int sscExtras$trainerHands() { return sscExtras$morphReady ? TrainerMorphs.tracked((PlayerEntity)(Object)this, true) : 0; }
    public int sscExtras$trainerFeet() { return sscExtras$morphReady ? TrainerMorphs.tracked((PlayerEntity)(Object)this, false) : 0; }
    public int sscExtras$trainerEquipment() { return sscExtras$morphReady ? ((PlayerEntity)(Object)this).getDataTracker().get(TRAINER_EQUIPMENT) : 0; }
    public int sscExtras$trainerQuad() { return sscExtras$morphReady ? ((PlayerEntity)(Object)this).getDataTracker().get(TRAINER_QUAD) : 0; }
    public void sscExtras$trainerSnapshot(int quad, int equipment) {
        var tracker = ((PlayerEntity)(Object)this).getDataTracker();
        tracker.set(TRAINER_EQUIPMENT, equipment); tracker.set(TRAINER_QUAD, quad);
    }
    @Inject(method = "initDataTracker", at = @At("TAIL"))
    private void bodyMorphInit(CallbackInfo ci) {
        var tracker = ((PlayerEntity)(Object)this).getDataTracker();
        tracker.startTracking(BODY_MORPH, new NbtCompound());
        tracker.startTracking(TRAINER_EQUIPMENT, 0); tracker.startTracking(TRAINER_QUAD, 0);
        sscExtras$morphReady = true;
    }
    @Inject(method = "tick", at = @At("TAIL"))
    private void bodyMorphTick(CallbackInfo ci) {
        if ((Object)this instanceof ServerPlayerEntity player) {
            QuadrupedalTrainer.tick(player); BodyMorphs.tick(player);
            Stretchers.refreshPants(player);
        }
    }
    @ModifyExpressionValue(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/player/PlayerEntity;getAttributeValue(Lnet/minecraft/entity/attribute/EntityAttribute;)D", ordinal = 0))
    private double bodyMorphClawDamage(double damage) {
        return damage + Claws.attackBonus((PlayerEntity)(Object)this);
    }
    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void bodyMorphSave(NbtCompound nbt, CallbackInfo ci) {
        sscExtras$morph.write(nbt); sscExtras$trainer.write(nbt);
    }
    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void bodyMorphLoad(NbtCompound nbt, CallbackInfo ci) {
        sscExtras$morph.read(nbt); sscExtras$trainer.read(nbt);
        sscExtras$trainer.sync((PlayerEntity)(Object)this, 0);
    }
}
