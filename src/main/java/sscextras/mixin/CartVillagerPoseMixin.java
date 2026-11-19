package sscextras.mixin;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.VillagerResemblingModel;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.cart.CartEntity;

/** Villager-family models omit vanilla's biped riding pose; apply it only in our wagon. */
@Mixin(VillagerResemblingModel.class)
public abstract class CartVillagerPoseMixin {
    @Shadow @Final private ModelPart rightLeg;
    @Shadow @Final private ModelPart leftLeg;
    @Unique private boolean sscExtras$seated;
    @Inject(method="setAngles",at=@At("TAIL"))
    private void sscExtras$cartSeat(Entity entity,float limbAngle,float limbDistance,float progress,float headYaw,float headPitch,CallbackInfo ci){
        if(entity.getVehicle() instanceof CartEntity){
            rightLeg.pitch=leftLeg.pitch=-1.4137167f;
            rightLeg.yaw=.31415927f;leftLeg.yaw=-.31415927f;
            rightLeg.roll=.07853982f;leftLeg.roll=-.07853982f;
            sscExtras$seated=true;
        }else if(sscExtras$seated){
            // Native setAngles already resets pitch/yaw, but does not write roll.
            rightLeg.roll=leftLeg.roll=0;sscExtras$seated=false;
        }
    }
}
