package sscextras.mixin;

import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.client.EarthenDrakeAnimation;

@Mixin(PlayerEntityModel.class)
public abstract class DrakeSoulPostureMixin {
    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void sscExtras$resetMorphOffsets(LivingEntity entity, float limbAngle, float limbDistance, float age,
            float headYaw, float headPitch, CallbackInfo ci) {
        sscextras.client.FarmFittingPose.reset((PlayerEntityModel<?>)(Object)this);
        sscextras.client.bodymorph.BodyMorphModels.reset((PlayerEntityModel<?>)(Object)this);
    }
    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void sscExtras$soulPosture(LivingEntity entity, float limbAngle, float limbDistance, float age,
            float headYaw, float headPitch, CallbackInfo ci) {
        if (entity instanceof PlayerEntity player) {
            EarthenDrakeAnimation.poseSoulBody((PlayerEntityModel<?>)(Object)this, player, limbAngle, limbDistance, age, headYaw, headPitch);
            sscextras.client.FarmFittingPose.apply((PlayerEntityModel<?>)(Object)this,player);
            if (!((Object)this instanceof sscextras.client.AuthoredPlayerModel))
                sscextras.client.bodymorph.BodyMorphModels.apply((PlayerEntityModel<?>)(Object)this, player);
            sscextras.client.FarmFittingPose.align((PlayerEntityModel<?>)(Object)this,player);
        }
    }
}
