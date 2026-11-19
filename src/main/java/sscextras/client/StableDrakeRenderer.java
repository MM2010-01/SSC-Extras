package sscextras.client;

import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import sscextras.entities.drakes.*;
import sscextras.items.collar.Collars;
import sscextras.entities.drakes.StableDrakeEntity;
import sscextras.events.drakes.DrakeAttention;

public final class StableDrakeRenderer extends GeoEntityRenderer<StableDrakeEntity> {
    public StableDrakeRenderer(EntityRendererFactory.Context context) {
        super(context, new Model());
        withScale(1.5f);
        shadowRadius = .8f;
        addRenderLayer(new GeoRenderLayer<StableDrakeEntity>(this) {
            private final DrakeGearModel gear = new DrakeGearModel(3);
            private final CollarModel collar = new CollarModel();
            @Override public void renderForBone(MatrixStack matrices, StableDrakeEntity drake, GeoBone bone, RenderLayer type,
                    VertexConsumerProvider buffers, VertexConsumer buffer, float tickDelta, int light, int overlay) {
                gear.render(bone.getName(), matrices, buffers, light, drake.hasReins(), drake.isSaddled(), drake.hasChest(), false, drake.hasVanillaSaddle(), drake.hasBlinkers(), drake.hasClosedBlinkers());
                if (bone.getName().equals("bipedBody") && drake.getEquippedStack(EquipmentSlot.HEAD).isOf(Collars.CURSED)) {
                    matrices.push();
                    matrices.translate(0, .7125, .340625);
                    matrices.scale(1, -1, -1);
                    matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_X.rotationDegrees(35));
                    matrices.scale(.66f, .65f, .64f);
                    collar.render(matrices, buffers, light, true);
                    matrices.pop();
                }
                buffers.getBuffer(type);
            }
        });
    }

    @Override protected void applyRotations(StableDrakeEntity drake, MatrixStack matrices, float age, float yaw,
            float tickDelta) {
        PetrificationModelPose.transform("stable_drake", matrices,
                () -> super.applyRotations(drake, matrices, age, yaw + 180, tickDelta));
    }
    @Override protected float getDeathMaxRotation(StableDrakeEntity drake) {
        return drake.deathTime > 0 && sscextras.entities.petrification.Petrification.stoneAppearance(drake) ? 0 : super.getDeathMaxRotation(drake);
    }
    @Override public int getPackedOverlay(StableDrakeEntity drake, float u) {
        return sscextras.entities.petrification.Petrification.stoneAppearance(drake) ? OverlayTexture.DEFAULT_UV : super.getPackedOverlay(drake, u);
    }

    private static final class Model extends GeoModel<StableDrakeEntity> {
        @Override public Identifier getModelResource(StableDrakeEntity drake) { return EarthenDrake.id("geo/entity/stable_drake.geo.json"); }
        @Override public Identifier getTextureResource(StableDrakeEntity drake) { return sscextras.entities.petrification.Petrification.replaceTexture(drake)
                ? PetrificationClient.texture(EarthenDrake.id("textures/form/earthen_drake.png")) : EarthenDrake.id("textures/form/earthen_drake.png"); }
        @Override public Identifier getAnimationResource(StableDrakeEntity drake) { return EarthenDrake.id("animations/stable_drake.animation.json"); }

        @Override public void setCustomAnimations(StableDrakeEntity drake, long instanceId, AnimationState<StableDrakeEntity> state) {
            float time = drake.age + state.getPartialTick();
            float swing = MathHelper.sin(state.getLimbSwing() * .65f) * Math.min(.5f, state.getLimbSwingAmount()) * .7f;
            if (sscextras.entities.petrification.Petrification.poseLocked(drake)) {
                var frozen = sscextras.entities.petrification.Petrification.state(drake);
                time = frozen.animationAge;
                swing = MathHelper.sin(frozen.limbPos * .65f) * Math.min(.5f, frozen.limbSpeed) * .7f;
            }
            final float limbSwing = swing;
            getBone("bipedLeftArm").ifPresent(bone -> bone.setRotX(limbSwing));
            getBone("bipedRightArm").ifPresent(bone -> bone.setRotX(-limbSwing));
            getBone("bipedLeftLeg").ifPresent(bone -> bone.setRotX(-limbSwing));
            getBone("bipedRightLeg").ifPresent(bone -> bone.setRotX(limbSwing));
            for (int i = 0; i < 5; i++) {
                float yaw = DrakeAttention.beingPetted(drake) ? DrakeAttention.wag(time, i)
                        : MathHelper.sin(time * .04f - i * .55f) * .035f;
                getBone("tail_" + i).ifPresent(bone -> bone.setRotY(yaw));
            }
            getBone("bipedHead").ifPresent(bone -> {
                bone.setRotY(MathHelper.clamp(MathHelper.wrapDegrees(drake.headYaw - drake.bodyYaw), -12, 12) * MathHelper.RADIANS_PER_DEGREE);
                bone.setRotX(MathHelper.clamp(drake.getPitch(), -8, 8) * MathHelper.RADIANS_PER_DEGREE);
            });
            PetrificationFormPose.apply(drake, getModelResource(drake).toString(), getAnimationProcessor().getRegisteredBones());
        }
    }
}
