package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.CapeFeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.Unique;
import sscextras.entities.player.PlayerStance;

/** Keep vanilla cape geometry/cloth motion attached to the actual animated torso. */
@Mixin(CapeFeatureRenderer.class)
public abstract class StanceCapeMixin extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {
    @Unique private AbstractClientPlayerEntity sscExtras$capePlayer;

    protected StanceCapeMixin(FeatureRendererContext<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> context) { super(context); }

    @Inject(method = "render*", at = @At("HEAD"))
    private void capturePlayer(MatrixStack matrices, VertexConsumerProvider buffers, int light,
            AbstractClientPlayerEntity player, float limb, float speed, float delta, float age, float yaw, float pitch, CallbackInfo ci) {
        sscExtras$capePlayer = player;
    }

    @Inject(method = "render*", at = @At("RETURN"))
    private void releasePlayer(MatrixStack matrices, VertexConsumerProvider buffers, int light,
            AbstractClientPlayerEntity player, float limb, float speed, float delta, float age, float yaw, float pitch, CallbackInfo ci) {
        sscExtras$capePlayer = null;
    }

    @WrapOperation(method = "render*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;translate(FFF)V"))
    private void attachCape(MatrixStack matrices, float x, float y, float z, Operation<Void> original) {
        if (sscExtras$capePlayer != null && PlayerStance.genericQuadruped(sscExtras$capePlayer)) {
            getContextModel().body.rotate(matrices);
            original.call(matrices, 0f, 0f, .125f);
        } else original.call(matrices, x, y, z);
    }

    @ModifyArg(method = "render*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/math/RotationAxis;rotationDegrees(F)Lorg/joml/Quaternionf;", ordinal = 0), index = 0)
    private float quadClothMotion(float angle) {
        if (sscExtras$capePlayer == null || !PlayerStance.genericQuadruped(sscExtras$capePlayer)) return angle;
        // The torso already includes crouching. Use SSC's feral cloth range.
        return 6 + MathHelper.clamp(angle - 6 - (sscExtras$capePlayer.isInSneakingPose() ? 25 : 0), -10, 35);
    }
}
