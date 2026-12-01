package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.onixary.shapeShifterCurseFabric.features.CustomFeralItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeGolemRig;

@Mixin(HeldItemRenderer.class)
public abstract class DrakeShoesFirstPersonMixin {
    @Shadow private ItemStack mainHand;
    @Shadow private float prevEquipProgressMainHand;
    @Shadow private float equipProgressMainHand;
    @Unique private CustomFeralItemRenderer sscExtras$mouthRenderer;

    // Select the mouth before Forge's RenderHandEvent or First Person Model can hide the vanilla arm.
    @ModifyExpressionValue(method = "renderItem(FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider$Immediate;Lnet/minecraft/client/network/ClientPlayerEntity;I)V",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/item/HeldItemRenderer$HandRenderType;renderMainHand:Z"))
    private boolean sscExtras$renderGolemBite(boolean renderMainHand, float delta, MatrixStack matrices,
            VertexConsumerProvider.Immediate vertices, ClientPlayerEntity player, int light) {
        var client = MinecraftClient.getInstance();
        var camera = client.gameRenderer.getCamera();
        if (!renderMainHand || mainHand.isEmpty() || camera.getFocusedEntity() != player || camera.isThirdPerson() || !DrakeGolem.is(player))
            return renderMainHand;
        if (sscExtras$mouthRenderer == null)
            sscExtras$mouthRenderer = new CustomFeralItemRenderer(client, client.getEntityRenderDispatcher(), client.getItemRenderer());

        matrices.push();
        try {
            matrices.translate(0, DrakeGolemRig.EYE_Y - DrakeGolemRig.MOUTH_Y, DrakeGolemRig.MOUTH_Z - DrakeGolemRig.EYE_Z);
            matrices.scale(.32f, .32f, .32f);
            if (!mainHand.isOf(Items.FILLED_MAP)) {
                int side = player.getMainArm() == Arm.RIGHT ? 1 : -1;
                // The bite grips the near edge. Turn ordinary items across the muzzle so flat sprites show their face.
                matrices.translate(0, 0, -.32f);
                switch (mainHand.getUseAction()) {
                    case NONE, EAT, DRINK -> matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(65 * side));
                }
                // Cancel SSC's neutral hand offset while retaining its equip, swing and use motion.
                matrices.translate(-.56f * side, .52f, .72f);
            }
            float swing = player.preferredHand == Hand.OFF_HAND ? 0 : player.getHandSwingProgress(delta);
            float equip = 1 - MathHelper.lerp(delta, prevEquipProgressMainHand, equipProgressMainHand);
            sscExtras$mouthRenderer.mainHand = mainHand;
            sscExtras$mouthRenderer.renderFirstPersonItem(player, delta, player.getPitch(delta), Hand.MAIN_HAND,
                    swing, mainHand, equip, matrices, vertices, light);
        } finally {
            sscExtras$mouthRenderer.mainHand = ItemStack.EMPTY;
            matrices.pop();
        }
        return false;
    }

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true)
    private void sscExtras$mouthHeldItem(AbstractClientPlayerEntity player, float tickDelta, float pitch, Hand hand,
            float swing, ItemStack stack, float equip, MatrixStack matrices, VertexConsumerProvider vertices, int light, CallbackInfo ci) {
        if (!stack.isEmpty() && DrakeFeralization.carriesInMouth(player)) ci.cancel();
    }
}
