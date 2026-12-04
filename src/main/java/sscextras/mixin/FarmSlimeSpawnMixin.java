package sscextras.mixin;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.structures.farm.FarmSite;

@Mixin(SlimeEntity.class)
public abstract class FarmSlimeSpawnMixin {
    @Inject(method = "canSpawn", at = @At("RETURN"), cancellable = true)
    private static void sscExtras$farm(EntityType<SlimeEntity> type, WorldAccess world, SpawnReason reason,
                                      BlockPos pos, Random random, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && type == EntityType.SLIME && world instanceof ServerWorld server
                && FarmSite.containing(server, pos) != null) result.setReturnValue(false);
    }
}
