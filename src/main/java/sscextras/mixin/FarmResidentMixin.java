package sscextras.mixin;

import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.data.*;
import net.minecraft.nbt.NbtCompound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.events.farm.FarmResidentData;
import sscextras.events.farm.FarmerTravelOffers;

@Mixin(VillagerEntity.class)
public abstract class FarmResidentMixin implements FarmResidentData.Owner {
    @Unique private final FarmResidentData sscExtras$farm = new FarmResidentData();
    @Unique private static final TrackedData<Boolean> SSC_FARM_TRADER = DataTracker.registerData(VillagerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    public FarmResidentData sscExtras$farmResident() { return sscExtras$farm; }
    @Inject(method = "initDataTracker", at = @At("TAIL"))
    private void initFarm(CallbackInfo ci) { ((VillagerEntity)(Object)this).getDataTracker().startTracking(SSC_FARM_TRADER, false); }
    public boolean sscExtras$farmTrader() { return ((VillagerEntity)(Object)this).getDataTracker().get(SSC_FARM_TRADER); }
    public void sscExtras$farmTrader(boolean value) { ((VillagerEntity)(Object)this).getDataTracker().set(SSC_FARM_TRADER, value); }
    @Inject(method = "prepareOffersFor", at = @At("HEAD"))
    private void sscExtras$prepareTravelOffers(PlayerEntity customer, CallbackInfo ci) {
        FarmerTravelOffers.prepare((VillagerEntity)(Object)this);
    }
    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void saveFarm(NbtCompound tag, CallbackInfo ci) { tag.put("SscExtrasFarm", sscExtras$farm.write()); }
    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void loadFarm(NbtCompound tag, CallbackInfo ci) {
        sscExtras$farm.read(tag.getCompound("SscExtrasFarm")); sscExtras$farmTrader(sscExtras$farm.farm != null);
    }
}
