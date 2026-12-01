package sscextras.mixin;

import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.onixary.shapeShifterCurseFabric.player_form.PlayerFormBodyType;
import net.onixary.shapeShifterCurseFabric.features.MouthItemFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.client.DrakeCameraControl;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeGolemRig;

@Mixin(value = MouthItemFeature.class, remap = false)
public abstract class DrakeMouthItemMixin {
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final
    private net.minecraft.client.render.item.HeldItemRenderer heldItemRenderer;
    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method = "renderItemInMouth")
    private void sscExtras$golemMouth(MatrixStack matrices, VertexConsumerProvider vertices, int light,
            LivingEntity entity, ItemStack stack, float yaw, float pitch,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        if (!(entity instanceof net.minecraft.client.network.AbstractClientPlayerEntity player)
                || !DrakeGolem.is(player)
                || !(net.minecraft.client.MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(player)
                    instanceof net.minecraft.client.render.entity.PlayerEntityRenderer renderer)
                || !(renderer.getModel() instanceof sscextras.client.DrakeGolemPlayerModel model)) {
            original.call(matrices, vertices, light, entity, stack, yaw, pitch); return;
        }
        if (DrakeCameraControl.firstPersonBody(player)) return;
        matrices.push(); model.transform(matrices, "bipedHead");
        matrices.translate(0, DrakeGolemRig.MOUTH_Y, DrakeGolemRig.MOUTH_Z);
        matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(90));
        matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(180));
        heldItemRenderer.renderItem(entity, stack,
                net.minecraft.client.render.model.json.ModelTransformationMode.GROUND, false, matrices, vertices, light);
        matrices.pop();
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
            target = "Ldev/tr7zw/firstperson/FirstPersonModelCore;isEnabled()Z"))
    private boolean sscExtras$skipOnlyWorldMouth(boolean enabled) {
        var player = net.minecraft.client.MinecraftClient.getInstance().player;
        return enabled && (player == null || !DrakeGolem.is(player) || DrakeCameraControl.firstPersonBody(player));
    }

    @ModifyVariable(method = "renderItemInMouth", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float sscExtras$shoeingMouthYaw(float yaw, MatrixStack matrices, VertexConsumerProvider vertices,
            int light, LivingEntity entity, ItemStack stack, float headYaw, float headPitch) {
        return entity instanceof PlayerEntity player && sscextras.events.drakes.DrakeSoulbinding.shoeing(player) ? 0 : yaw;
    }

    @ModifyVariable(method = "renderItemInMouth", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float sscExtras$shoeingMouthPitch(float pitch, MatrixStack matrices, VertexConsumerProvider vertices,
            int light, LivingEntity entity, ItemStack stack, float headYaw, float headPitch) {
        if (!(entity instanceof PlayerEntity player) || !sscextras.events.drakes.DrakeSoulbinding.shoeing(player)) return pitch;
        return EarthenDrake.stage(player) == 3 ? .45f * net.minecraft.util.math.MathHelper.DEGREES_PER_RADIAN : 0;
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/onixary/shapeShifterCurseFabric/player_form/IForm;getBodyType()Lnet/onixary/shapeShifterCurseFabric/player_form/PlayerFormBodyType;"))
    private PlayerFormBodyType sscExtras$feralMouth(PlayerFormBodyType type, MatrixStack matrices, VertexConsumerProvider vertices,
            int light, LivingEntity entity, float limbAngle, float limbDistance, float tickDelta, float age, float yaw, float pitch) {
        return entity instanceof PlayerEntity player && DrakeFeralization.carriesInMouth(player) ? PlayerFormBodyType.FERAL : type;
    }

    @ModifyExpressionValue(method = "renderItemInMouth", at = @At(value = "INVOKE",
            target = "Lnet/onixary/shapeShifterCurseFabric/util/FeralRenderUtils;isFeralMouthItemBlackListed(Lnet/minecraft/item/ItemStack;)Z", remap = true))
    private boolean sscExtras$carryInMouth(boolean blacklisted, MatrixStack matrices, VertexConsumerProvider vertices,
            int light, LivingEntity entity, ItemStack stack, float yaw, float pitch) {
        return blacklisted && !(entity instanceof PlayerEntity player && DrakeFeralization.carriesInMouth(player));
    }
    @ModifyArgs(method = "renderItemInMouth", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/util/math/MatrixStack;translate(DDD)V", ordinal = 0, remap = true))
    private void sscExtras$snoutPosition(Args args, MatrixStack matrices, VertexConsumerProvider vertices,
            int light, LivingEntity entity, ItemStack stack, float yaw, float pitch) {
        if (!(entity instanceof PlayerEntity player)) return;
        int stage = EarthenDrake.stage(player);
        if (stage < 2) {
            if (stage >= 0 && DrakeFeralization.carriesInMouth(player)) args.set(2, stage == 1 ? -.43 : -.37);
            return;
        }
        args.set(0, stage == 2 ? 0.0625 : 0.05);
        args.set(1, stage == 2 ? 0.04 : 0.107);
        args.set(2, stage == 2 ? -0.47 : -0.372);
    }

    @ModifyArgs(method = "renderItemInMouth", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/util/math/MatrixStack;scale(FFF)V", ordinal = 0, remap = true))
    private void sscExtras$mouthItemScale(Args args, MatrixStack matrices, VertexConsumerProvider vertices,
            int light, LivingEntity entity, ItemStack stack, float yaw, float pitch) {
        if (!(entity instanceof PlayerEntity player)) return;
        int stage = EarthenDrake.stage(player);
        if (stage < 2) {
            if (stage >= 0 && DrakeFeralization.carriesInMouth(player)) {
                args.set(0, 1.0f); args.set(1, 1.0f); args.set(2, 1.0f);
            }
            return;
        }
        float scale = stage == 2 ? 1.0f : 0.8f;
        args.set(0, scale);
        args.set(1, scale);
        args.set(2, scale);
    }
}
