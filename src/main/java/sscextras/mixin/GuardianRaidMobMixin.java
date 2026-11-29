package sscextras.mixin;

import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.world.Difficulty;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.guardian.GuardianMonsterWave;

@Mixin(MobEntity.class)
public abstract class GuardianRaidMobMixin implements GuardianMonsterWave.Member {
    @Unique private static final TrackedData<Integer> SSC_EXTRAS_GUARDIAN_RAID =
            DataTracker.registerData(MobEntity.class, TrackedDataHandlerRegistry.INTEGER);

    @Inject(method = "initDataTracker", at = @At("TAIL"))
    private void sscextras$initRaid(CallbackInfo ci) {
        ((MobEntity)(Object)this).getDataTracker().startTracking(SSC_EXTRAS_GUARDIAN_RAID, 0);
    }

    @Override public int guardianRaidId() { return ((MobEntity)(Object)this).getDataTracker().get(SSC_EXTRAS_GUARDIAN_RAID); }
    @Override public void guardianRaidId(int id) { ((MobEntity)(Object)this).getDataTracker().set(SSC_EXTRAS_GUARDIAN_RAID, id); }

    @Inject(method = "checkDespawn", at = @At("HEAD"), cancellable = true)
    private void sscextras$keepWaveMember(CallbackInfo ci) {
        if (guardianRaidId() != 0 && ((MobEntity)(Object)this).getWorld().getDifficulty() != Difficulty.PEACEFUL) ci.cancel();
    }
}
