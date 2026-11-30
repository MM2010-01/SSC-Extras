package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.level.ServerWorldProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import sscextras.entities.guardian.GuardianRaids;
import sscextras.entities.guardian.GuardianSleep;
import sscextras.events.farm.FarmLabor;

@Mixin(ServerWorld.class)
public abstract class GuardianSleepWorldMixin {
    @ModifyArg(method = "updateSleepingPlayers", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/SleepManager;update(Ljava/util/List;)Z"), index = 0)
    private List<ServerPlayerEntity> sscExtras$nightVoters(List<ServerPlayerEntity> players) {
        return GuardianSleep.nightVoters(players);
    }

    @WrapOperation(method = "setTimeOfDay", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ServerWorldProperties;setTimeOfDay(J)V"))
    private void sscExtras$refreshNightVote(ServerWorldProperties properties, long time, Operation<Void> original) {
        long previous = properties.getTimeOfDay();
        original.call(properties, time);
        var world = (ServerWorld)(Object)this;
        FarmLabor.timeAdvanced(world, previous, properties.getTimeOfDay());
        if (GuardianRaids.raidNight(previous) != GuardianRaids.raidNight(time)) world.updateSleepingPlayers();
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerWorld;setTimeOfDay(J)V"))
    private void sscExtras$skipToNight(ServerWorld world, long target, Operation<Void> original) {
        long next = GuardianSleep.skipTarget(world, target); GuardianSleep.skipped(world, next); original.call(world, next);
    }
}
