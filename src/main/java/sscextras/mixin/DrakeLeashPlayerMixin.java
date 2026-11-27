package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.events.drakes.DrakeLeashing;

@Mixin(PlayerEntity.class)
public abstract class DrakeLeashPlayerMixin extends LivingEntity implements DrakeLeashing.State {
    protected DrakeLeashPlayerMixin(EntityType<? extends LivingEntity> type, World world) { super(type, world); }

    @Override public float getStepHeight() {
        var player = (PlayerEntity)(Object)this;
        return DrakeLeashing.stepHeight(player, super.getStepHeight()) + (sscextras.entities.guardian.RuneboundGuardian.stage(player) >= 2 ? 1 : 0);
    }

    @Inject(method = "adjustMovementForSneaking", at = @At("HEAD"), cancellable = true)
    private void sscExtras$pullOverLedge(Vec3d movement, MovementType type, CallbackInfoReturnable<Vec3d> cir) {
        if (DrakeLeashing.tautPillagerLead((PlayerEntity)(Object)this)) cir.setReturnValue(movement);
    }

    @Unique private static final TrackedData<Integer> SSC_EXTRAS_LEASH = DataTracker.registerData(PlayerEntity.class, TrackedDataHandlerRegistry.INTEGER);
    @Unique private static final TrackedData<Float> SSC_EXTRAS_ESCORT_SLACK = DataTracker.registerData(PlayerEntity.class, TrackedDataHandlerRegistry.FLOAT);
    @Unique private final DrakeLeashing.Leash sscExtras$leash = new DrakeLeashing.Leash();
    public DrakeLeashing.Leash sscExtras$leash() { return sscExtras$leash; }
    public int sscExtras$leashHolderId() { return ((PlayerEntity)(Object)this).getDataTracker().get(SSC_EXTRAS_LEASH); }
    public void sscExtras$leashHolderId(int id) { ((PlayerEntity)(Object)this).getDataTracker().set(SSC_EXTRAS_LEASH, id); }
    public float sscExtras$escortSlack() { return getDataTracker().get(SSC_EXTRAS_ESCORT_SLACK); }
    public void sscExtras$escortSlack(float blocks) { getDataTracker().set(SSC_EXTRAS_ESCORT_SLACK, blocks); }

    @Inject(method = "initDataTracker", at = @At("TAIL"))
    private void sscExtras$initLeash(CallbackInfo ci) {
        getDataTracker().startTracking(SSC_EXTRAS_LEASH, 0);
        getDataTracker().startTracking(SSC_EXTRAS_ESCORT_SLACK, 0f);
    }
    @Inject(method = "tick", at = @At("TAIL"))
    private void sscExtras$tickLeash(CallbackInfo ci) { sscExtras$leash.tick((PlayerEntity)(Object)this); }
    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void sscExtras$saveLeash(NbtCompound nbt, CallbackInfo ci) { sscExtras$leash.write(nbt); }
    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void sscExtras$loadLeash(NbtCompound nbt, CallbackInfo ci) { sscExtras$leash.read(nbt); }
}
