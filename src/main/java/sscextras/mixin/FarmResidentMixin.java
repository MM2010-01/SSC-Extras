package sscextras.mixin;

import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.nbt.NbtCompound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.farm.FarmResidentData;

@Mixin(VillagerEntity.class)
public abstract class FarmResidentMixin implements FarmResidentData.Owner {
    @Unique private final FarmResidentData sscExtras$farm = new FarmResidentData();
    public FarmResidentData sscExtras$farmResident() { return sscExtras$farm; }
    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void saveFarm(NbtCompound tag, CallbackInfo ci) { tag.put("SscExtrasFarm", sscExtras$farm.write()); }
    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void loadFarm(NbtCompound tag, CallbackInfo ci) { sscExtras$farm.read(tag.getCompound("SscExtrasFarm")); }
}
