package sscextras.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.GameMode;
import sscextras.entities.guardian.GuardianCores;

@Mixin(ServerPlayerEntity.class)
public abstract class GuardianCoreSpawnMixin {
    @Inject(method = "changeGameMode", at = @At("HEAD"), cancellable = true)
    private void sscExtras$detachedMode(GameMode requested, CallbackInfoReturnable<Boolean> cir) {
        if (GuardianCores.deferGameMode((ServerPlayerEntity)(Object)this, requested)) cir.setReturnValue(false);
    }
    @Inject(method = "triggerItemPickedUpByEntityCriteria", at = @At("HEAD"))
    private void sscExtras$creativePickup(net.minecraft.entity.ItemEntity item, CallbackInfo ci) {
        sscextras.entities.guardian.CreativeCoreRemoval.pickedUp((ServerPlayerEntity)(Object)this, item);
    }
    @Inject(method = "onSpawn", at = @At("HEAD"))
    private void sscExtras$copiedAccessorySlots(CallbackInfo ci) {
        sscextras.entities.guardian.GuardianCores.beforeSpawn((ServerPlayerEntity)(Object)this);
    }
}
