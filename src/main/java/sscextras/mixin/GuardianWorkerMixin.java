package sscextras.mixin;
import sscextras.events.VillagerWork;
import net.minecraft.entity.passive.VillagerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(VillagerEntity.class)
public abstract class GuardianWorkerMixin {
    @Inject(method="mobTick",at=@At("HEAD"),cancellable=true)
    private void guardianRitualWork(CallbackInfo ci) {
        var villager = (VillagerEntity)(Object)this;
        if (!villager.getWorld().isClient) {
            var farm = sscextras.events.farm.FarmStorage.data(villager);
            if (farm.farm != null) VillagerWork.leaveWater(villager, farm);
            if (sscextras.events.farm.FarmCoreRecovery.tickGuardBearer(villager, farm)) { ci.cancel(); return; }
            if (!sscextras.events.farm.FarmStorage.carryRoomCrate(villager)) farm.maintenance.tick(villager, farm.farm);
            if (farm.patrol.tick(villager, farm.farm)) ci.cancel();
        }
        if(VillagerWork.isWorker(villager))ci.cancel();
    }
}
