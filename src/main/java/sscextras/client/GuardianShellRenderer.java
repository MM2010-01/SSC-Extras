package sscextras.client;

import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import sscextras.entities.guardian.GuardianShellEntity;

public final class GuardianShellRenderer extends EntityRenderer<GuardianShellEntity> {
    private DrakeGearModel drakeSaddle;
    private net.onixary.shapeShifterCurseFabric.items.armors.MorphscaleArmorRenderer drakeArmor;
    private net.onixary.shapeShifterCurseFabric.items.armors.NetheriteMorphscaleArmorRenderer drakeNetheriteArmor;
    private final net.minecraft.client.render.entity.model.PlayerEntityModel<GuardianShellEntity> pose;
    private DrakeGolemPlayerModel drake;
    public GuardianShellRenderer(EntityRendererFactory.Context context) {
        super(context); shadowRadius = .7f;
        pose = new net.minecraft.client.render.entity.model.PlayerEntityModel<>(context.getPart(net.minecraft.client.render.entity.model.EntityModelLayers.PLAYER), false);
    }
    @Override public Identifier getTexture(GuardianShellEntity entity) {
        return entity.drake() ? DrakeGolemPlayerModel.texture(entity.weathered(), false, false)
                : GuardianMesh.permanentTexture(entity.weathered(), entity.awake(), false);
    }
    @Override public void render(GuardianShellEntity entity, float yaw, float delta, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        if (CarvedRendering.render(entity, yaw, delta, matrices, buffers, light)) { super.render(entity, yaw, delta, matrices, buffers, light); return; }
        matrices.push();
        float bodyYaw = net.minecraft.util.math.MathHelper.lerpAngleDegrees(delta, entity.prevBodyYaw, entity.bodyYaw);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180-bodyYaw));
        if (entity.drake()) {
            if (drake == null) drake = new DrakeGolemPlayerModel();
            matrices.scale(-1, -1, 1); matrices.translate(0, -1.501, 0);
            drake.renderShell(entity, delta, matrices, buffers, light);
            if (entity.drakeGear().saddle()) {
                if (drakeSaddle == null) drakeSaddle = new DrakeGearModel(-1);
                DrakeGearFeatureRenderer.authoredSaddle(drake, drakeSaddle, matrices, buffers, light, entity.drakeGear().vanillaSaddle());
            }
            for (var slot : net.minecraft.entity.EquipmentSlot.values()) {
                var stack = entity.drakeArmor(slot);
                if (stack.getItem() instanceof net.onixary.shapeShifterCurseFabric.items.armors.MorphScaleArmor) {
                    if (drakeArmor == null) drakeArmor = new net.onixary.shapeShifterCurseFabric.items.armors.MorphscaleArmorRenderer();
                    armor(drakeArmor, entity, stack, slot, delta, matrices, buffers, light);
                } else if (stack.getItem() instanceof net.onixary.shapeShifterCurseFabric.items.armors.NetheriteMorphScaleArmor) {
                    if (drakeNetheriteArmor == null) drakeNetheriteArmor = new net.onixary.shapeShifterCurseFabric.items.armors.NetheriteMorphscaleArmorRenderer();
                    armor(drakeNetheriteArmor, entity, stack, slot, delta, matrices, buffers, light);
                }
            }
            matrices.pop(); super.render(entity, yaw, delta, matrices, buffers, light); return;
        }
        matrices.scale(-.9375f, -.9375f, .9375f); matrices.translate(0, -1.501, 0);
        float stride = entity.awake() && !entity.flying() ? entity.limbAnimator.getSpeed(delta) : 0;
        float phase = entity.limbAnimator.getPos(delta);
        pose.head.pitch = pose.head.yaw = pose.head.roll = 0;
        pose.leftArm.pitch = pose.rightLeg.pitch = (float)Math.cos(phase * .6662f) * stride * .65f;
        pose.rightArm.pitch = pose.leftLeg.pitch = (float)Math.cos(phase * .6662f + Math.PI) * stride * .65f;
        pose.leftArm.roll = pose.rightArm.roll = pose.leftArm.yaw = pose.rightArm.yaw = 0;
        if (entity.grabbing()) { pose.leftArm.pitch = pose.rightArm.pitch = -1.05f; pose.leftArm.roll = -.18f; pose.rightArm.roll = .18f; }
        PetrificationModelPose.playerModel(pose);
        GuardianMesh.get(entity.stage()).render(matrices, buffers, light, pose, entity.awake(), entity.weathered(), 1, null,
                entity.equipment(), new GuardianMesh.Motion(entity.corePresent(), false, entity.age + delta, phase, stride, !entity.awake(),
                        FormTailPhysics.Drag.NONE, entity.flying()),entity.bodyParts());
        matrices.pop();
        super.render(entity, yaw, delta, matrices, buffers, light);
    }

    private <T extends net.minecraft.item.Item & software.bernie.geckolib.animatable.GeoItem> void armor(
            software.bernie.geckolib.renderer.GeoArmorRenderer<T> renderer, GuardianShellEntity entity,
            net.minecraft.item.ItemStack stack, net.minecraft.entity.EquipmentSlot slot, float delta,
            MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        renderer.prepForRender(entity, stack, slot, drake);
        var item = renderer.getAnimatable();
        var layer = renderer.getRenderType(item, renderer.getTextureLocation(item), buffers, delta);
        var vertices = net.minecraft.client.render.item.ItemRenderer.getArmorGlintConsumer(buffers, layer, false, stack.hasGlint());
        renderer.defaultRender(matrices, item, buffers, layer, vertices, 0, delta, light);
    }
}
