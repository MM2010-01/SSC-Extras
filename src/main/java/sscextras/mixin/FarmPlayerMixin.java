package sscextras.mixin;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.data.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(PlayerEntity.class)
public abstract class FarmPlayerMixin implements sscextras.events.farm.FarmPresentation {
    @Unique private boolean sscExtras$farmReady;
    @Unique private static final TrackedData<String> SSC_FARM_NAME=DataTracker.registerData(PlayerEntity.class,TrackedDataHandlerRegistry.STRING);
    @Unique private static final TrackedData<Integer> SSC_FARM_FITTING=DataTracker.registerData(PlayerEntity.class,TrackedDataHandlerRegistry.INTEGER);
    @Unique private static final TrackedData<java.util.Optional<java.util.UUID>> SSC_FARM_CART=DataTracker.registerData(PlayerEntity.class,TrackedDataHandlerRegistry.OPTIONAL_UUID);
    @Inject(method="initDataTracker",at=@At("TAIL"))
    private void sscExtras$farmData(CallbackInfo ci){var t=((PlayerEntity)(Object)this).getDataTracker();t.startTracking(SSC_FARM_NAME,"");t.startTracking(SSC_FARM_FITTING,0);t.startTracking(SSC_FARM_CART,java.util.Optional.empty());sscExtras$farmReady=true;}
    public String sscExtras$farmName(){return sscExtras$farmReady?((PlayerEntity)(Object)this).getDataTracker().get(SSC_FARM_NAME):"";}
    public void sscExtras$farmName(String value){((PlayerEntity)(Object)this).getDataTracker().set(SSC_FARM_NAME,value);}
    public int sscExtras$fitting(){return sscExtras$farmReady?((PlayerEntity)(Object)this).getDataTracker().get(SSC_FARM_FITTING):0;}
    public void sscExtras$fitting(int value){((PlayerEntity)(Object)this).getDataTracker().set(SSC_FARM_FITTING,value);}
    public java.util.UUID sscExtras$workCart(){return sscExtras$farmReady?((PlayerEntity)(Object)this).getDataTracker().get(SSC_FARM_CART).orElse(null):null;}
    public void sscExtras$workCart(java.util.UUID value){((PlayerEntity)(Object)this).getDataTracker().set(SSC_FARM_CART,java.util.Optional.ofNullable(value));}
}
