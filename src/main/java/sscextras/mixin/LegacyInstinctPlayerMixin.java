package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.player.LegacyInstinctMigration;

@Mixin(PlayerEntity.class)
public abstract class LegacyInstinctPlayerMixin {
    // CCA 5.2.3 deserializes components after Entity.readCustomDataFromNbt returns.
    @Inject(method = "readCustomDataFromNbt", at = @At("HEAD"))
    private void sscExtras$migrateInstinct(NbtCompound nbt, CallbackInfo ci) {
        LegacyInstinctMigration.migratePlayerNbt(nbt);
    }
}
