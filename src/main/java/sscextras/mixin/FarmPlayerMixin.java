package sscextras.mixin;

import sscextras.events.farm.FarmPresentation;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.data.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(PlayerEntity.class)
public abstract class FarmPlayerMixin implements sscextras.events.farm.FarmPresentation {
    @Unique private boolean sscExtras$farmReady;
    @Unique private int sscExtras$previousFitting,sscExtras$currentFitting;
    @Unique private static final TrackedData<String> SSC_FARM_NAME=DataTracker.registerData(PlayerEntity.class,TrackedDataHandlerRegistry.STRING);
    @Unique private static final TrackedData<Integer> SSC_FARM_FITTING=DataTracker.registerData(PlayerEntity.class,TrackedDataHandlerRegistry.INTEGER);
    @Unique private static final TrackedData<java.util.Optional<java.util.UUID>> SSC_FARM_CART=DataTracker.registerData(PlayerEntity.class,TrackedDataHandlerRegistry.OPTIONAL_UUID);
    @Unique private static final TrackedData<java.util.Optional<GlobalPos>> SSC_SIGHT_PEDESTAL =
            DataTracker.registerData(PlayerEntity.class, TrackedDataHandlerRegistry.OPTIONAL_GLOBAL_POS);
    @Inject(method="initDataTracker",at=@At("TAIL"))
    private void sscExtras$farmData(CallbackInfo ci) {
        var tracker = ((PlayerEntity)(Object)this).getDataTracker();
        tracker.startTracking(SSC_FARM_NAME, "");
        tracker.startTracking(SSC_FARM_FITTING, 0);
        tracker.startTracking(SSC_FARM_CART, java.util.Optional.empty());
        tracker.startTracking(SSC_SIGHT_PEDESTAL, java.util.Optional.empty());
        sscExtras$farmReady = true;
    }
    public String sscExtras$farmName(){return sscExtras$farmReady?((PlayerEntity)(Object)this).getDataTracker().get(SSC_FARM_NAME):"";}
    public void sscExtras$farmName(String value){((PlayerEntity)(Object)this).getDataTracker().set(SSC_FARM_NAME,value);}
    public int sscExtras$fitting(){return sscExtras$farmReady?((PlayerEntity)(Object)this).getDataTracker().get(SSC_FARM_FITTING):0;}
    public void sscExtras$fitting(int value){((PlayerEntity)(Object)this).getDataTracker().set(SSC_FARM_FITTING,value);}
    @Inject(method="tick",at=@At("HEAD"))
    private void sscExtras$fittingFrame(CallbackInfo ci){
        if(!((PlayerEntity)(Object)this).getWorld().isClient)return;
        sscExtras$previousFitting=sscExtras$currentFitting;sscExtras$currentFitting=sscExtras$fitting();
        if(sscExtras$newFittingFrame(sscExtras$previousFitting,sscExtras$currentFitting))
            sscExtras$previousFitting=sscExtras$currentFitting;
    }
    @Unique private static boolean sscExtras$newFittingFrame(int before,int after){
        boolean collar = (after >>> 8 & 255) == FarmPresentation.COMMAND_COLLAR;
        return !collar && ((before&255)==0||(after&255)==0)||(before&0x1000ff00)!=(after&0x1000ff00)
                ||(after&255)<(before&255)||(after>>>16&4095)<(before>>>16&4095);
    }
    @Unique private float sscExtras$fittingFrame(float delta,int shift,int mask){
        int live=sscExtras$fitting();
        // A newly received action/restart takes effect immediately, never blending from the old action.
        if(!((PlayerEntity)(Object)this).getWorld().isClient||sscExtras$newFittingFrame(sscExtras$currentFitting,live))
            return live>>>shift&mask;
        // Select the float overload; native integer lerp would discard sub-tick motion.
        float before=sscExtras$previousFitting>>>shift&mask,after=sscExtras$currentFitting>>>shift&mask;
        return net.minecraft.util.math.MathHelper.lerp(delta,before,after);
    }
    public float sscExtras$fitting(float delta){return sscExtras$fittingFrame(delta,0,255);}
    public float sscExtras$actionTicks(float delta){return sscExtras$fittingFrame(delta,16,4095);}
    public java.util.UUID sscExtras$workCart(){return sscExtras$farmReady?((PlayerEntity)(Object)this).getDataTracker().get(SSC_FARM_CART).orElse(null):null;}
    public void sscExtras$workCart(java.util.UUID value){((PlayerEntity)(Object)this).getDataTracker().set(SSC_FARM_CART,java.util.Optional.ofNullable(value));}
    public GlobalPos sscExtras$sightPedestal() {
        return sscExtras$farmReady ? ((PlayerEntity)(Object)this).getDataTracker().get(SSC_SIGHT_PEDESTAL).orElse(null) : null;
    }
    public void sscExtras$sightPedestal(GlobalPos value) {
        ((PlayerEntity)(Object)this).getDataTracker().set(SSC_SIGHT_PEDESTAL, java.util.Optional.ofNullable(value));
    }
}
