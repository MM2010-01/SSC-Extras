package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.SleepManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.entities.guardian.GuardianSleep;

@Mixin(SleepManager.class)
public abstract class GuardianSleepCountMixin {
    @WrapOperation(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerPlayerEntity;isSleeping()Z"))
    private boolean sscExtras$countConfirmedSleep(ServerPlayerEntity player, Operation<Boolean> original) {
        return original.call(player) && GuardianSleep.allowsSleepVote(player);
    }
}
