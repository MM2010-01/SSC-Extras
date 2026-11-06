package sscextras.mixin;

import net.minecraft.entity.ai.brain.task.FarmerVillagerTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Farm residents supervise the implements; ordinary village farmers retain their native crop tasks. */
@Mixin(FarmerVillagerTask.class)
public abstract class FarmCropTaskMixin {
    @Inject(method = "shouldRun(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/VillagerEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void supervisedCrops(ServerWorld world, VillagerEntity villager, CallbackInfoReturnable<Boolean> result) {
        if (villager.getCommandTags().contains("ssc_extras_farm_farmer")) result.setReturnValue(false);
    }
}
