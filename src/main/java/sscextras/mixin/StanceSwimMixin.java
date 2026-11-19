package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.entities.player.PlayerStance;

@Mixin(PlayerEntityRenderer.class)
public abstract class StanceSwimMixin {
    @ModifyExpressionValue(method = "setupTransforms(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/client/util/math/MatrixStack;FFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/math/MathHelper;lerp(FFF)F"))
    private float quadrupedSwimPitch(float angle, AbstractClientPlayerEntity player,
            MatrixStack matrices, float age, float yaw, float delta) {
        // SSC's selected quad animation already lays the actual torso forward.
        // Keep vanilla's blended aim pitch, without laying it forward a second time.
        return PlayerStance.genericQuadruped(player) ? angle + 90 * player.getLeaningPitch(delta) : angle;
    }

    @WrapOperation(method = "setupTransforms(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/client/util/math/MatrixStack;FFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;translate(FFF)V"))
    private void quadrupedSwimOrigin(MatrixStack matrices, float x, float y, float z, Operation<Void> original,
            AbstractClientPlayerEntity player, MatrixStack incoming, float age, float yaw, float delta) {
        // This offset compensates for the upright-human quarter turn above.
        // PlayerAnimator still applies the quad rig's own body translation.
        if (!PlayerStance.genericQuadruped(player)) original.call(matrices, x, y, z);
    }
}
