package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.player.PlayerStance;

/** Horizontal sleep clips already lie down; vanilla's upright-body roll would stand them on end. */
@Mixin(LivingEntityRenderer.class)
public class DrakeGolemPoseMixin {
    @ModifyVariable(method="setupTransforms",at=@At("HEAD"),argsOnly=true,ordinal=1)
    private float sleepingFacing(float yaw, LivingEntity entity, MatrixStack matrices,
            float age, float bodyYaw, float delta) {
        // Retain the bed's facing when omitting only its upright-body roll.
        if(entity instanceof PlayerEntity player && player.isSleeping() && PlayerStance.genericQuadruped(player)) {
            var direction=player.getSleepingDirection();
            if(direction!=null)return direction.asRotation();
        }
        return yaw;
    }

    @ModifyExpressionValue(method={"render","setupTransforms"},at=@At(value="INVOKE",
            target="Lnet/minecraft/entity/LivingEntity;isInPose(Lnet/minecraft/entity/EntityPose;)Z"))
    private boolean golemSleepingTransform(boolean sleeping, LivingEntity entity) {
        return sleeping && !(entity instanceof PlayerEntity player
                && (DrakeGolem.is(player) || PlayerStance.genericQuadruped(player)));
    }
}
