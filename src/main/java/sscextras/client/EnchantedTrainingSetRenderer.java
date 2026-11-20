package sscextras.client;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import sscextras.entities.trainer.EnchantedTrainingSetEntity;
import sscextras.items.trainer.TrainingSetKind;
import sscextras.client.bodymorph.*;
import static sscextras.items.trainer.QuadrupedalTrainer.*;

/** An equipment-only rig: no player, skin, invisible body or replacement overlay. */
public final class EnchantedTrainingSetRenderer extends MobEntityRenderer<EnchantedTrainingSetEntity, EnchantedTrainingSetRenderer.Model> {
    private static final Identifier TEXTURE = id("textures/entity/collar.png");
    public EnchantedTrainingSetRenderer(EntityRendererFactory.Context context) { super(context, new Model(), .5f); }
    @Override public Identifier getTexture(EnchantedTrainingSetEntity entity) { return TEXTURE; }
    @Override public void render(EnchantedTrainingSetEntity entity, float yaw, float delta, MatrixStack matrices,
                                 VertexConsumerProvider buffers, int light) {
        model.buffers = layer -> ItemRenderer.getArmorGlintConsumer(buffers, layer, false, true);
        try { super.render(entity, yaw, delta, matrices, buffers, light); }
        finally { model.buffers = null; }
    }

    public static final class Model extends EntityModel<EnchantedTrainingSetEntity> {
        private final TrainerEquipmentModel equipment = new TrainerEquipmentModel();
        private final TrainerNeckModel neck = new TrainerNeckModel();
        private final ModelPart[] limbs = new ModelPart[4];
        private final ModelPart head = new ModelData().getRoot().createPart(32, 32);
        private final StretcherEquipmentModel stretchers = new StretcherEquipmentModel();
        private final net.minecraft.client.render.entity.model.PlayerEntityModel<EnchantedTrainingSetEntity> rig = createRig();
        private VertexConsumerProvider buffers;
        private int pieces;
        private boolean ground, drake;
        private static net.minecraft.client.render.entity.model.PlayerEntityModel<EnchantedTrainingSetEntity> createRig() {
            var data = net.minecraft.client.render.entity.model.PlayerEntityModel.getTexturedModelData(net.minecraft.client.model.Dilation.NONE, false);
            new NeckDeformation().add(data, false); new TailDeformation().add(data, false);
            return new net.minecraft.client.render.entity.model.PlayerEntityModel<>(data.getRoot().createPart(64, 64), false);
        }
        public Model() { for (int i = 0; i < 4; i++) limbs[i] = new ModelData().getRoot().createPart(32, 32); }
        @Override public void setAngles(EnchantedTrainingSetEntity mob, float angle, float distance, float age, float yaw, float pitch) {
            pieces = mob.pieces(); ground = mob.phase() != 2;
            drake = mob.kind() == TrainingSetKind.DRAKE;
            float crouch = mob.phase() == 1 ? 1 : 0;
            for (int i = 0; i < 4; i++) {
                boolean arm = i < 2, left = i % 2 == 0;
                var root = limbs[i];
                float stride = MathHelper.cos(angle * .9f + (i == 0 || i == 3 ? 0 : MathHelper.PI)) * Math.min(distance * 2, 1);
                root.pitch = ground ? stride * .35f + (arm ? -.28f : .28f) * crouch : arm ? -.7f : .65f;
                root.pivotX = (left ? 1 : -1) * (arm ? 4.6f : 5.6f);
                root.pivotZ = arm ? -5.5f : 6;
                var fit = TrainerLimbModel.straightMold(root, arm, left, ground, true);
                float sole = fit.ankle();
                float footPitch = root.pitch + fit.pitch();
                float bottom = MathHelper.cos(root.pitch) * sole;
                float corner = Float.NEGATIVE_INFINITY;
                for (float y : new float[]{-.45f, 2.5f}) for (float z : new float[]{-4.1f, 2.6f})
                    corner = Math.max(corner, MathHelper.cos(footPitch) * y - MathHelper.sin(footPitch) * z);
                root.pivotY = ground ? 24 - bottom - corner - Math.max(0, stride) * 1.4f : 11;
            }
            head.setPivot(0, 5.8f + crouch * 2.3f, -8);
            head.yaw = MathHelper.clamp(yaw, -25, 25) * MathHelper.RADIANS_PER_DEGREE;
            head.pitch = MathHelper.clamp(pitch, -15, 15) * MathHelper.RADIANS_PER_DEGREE;
            if (drake) {
                rig.body.setPivot(0, 10 + crouch * 2.3f, -6);
                rig.body.setAngles(MathHelper.HALF_PI, 0, 0);
                rig.head.copyTransform(head); rig.head.pivotY -= 2; rig.head.pivotZ -= 5.2f;
                NeckDeformation.poseJoints(rig, 1);
                TailDeformation.poseJoints(rig, 1, 1);
                var joints = TailDeformation.joints(rig);
                for (int i = 0; i < joints.length; i++) {
                    joints[i].yaw = MathHelper.sin(age / 6 - i * .7854f) * .05f
                            + MathHelper.cos(angle * .9f - i * .7854f) * Math.min(distance, 1) * .08f;
                }
                joints[0].pitch = 20 * MathHelper.RADIANS_PER_DEGREE;
                FormTailPhysics.counterTilt(joints[0], rig.body.pitch);
            }
        }
        @Override public void render(MatrixStack matrices, VertexConsumer ignored, int light, int overlay, float red, float green, float blue, float alpha) {
            if (buffers == null) return;
            for (int i = 0; i < 4; i++) if ((pieces & (i < 2 ? HANDS : FEET)) != 0)
                equipment.limb(matrices, buffers, light, limbs[i], i < 2, i % 2 == 0, false, ground, true);
            if (drake) {
                if ((pieces & NECK) != 0) StretcherMeshes.at("neck", 1).emit("gear", 1, matrices,
                        NeckDeformation.gearMatrices(rig, 1, 1, matrices),
                        buffers.getBuffer(net.minecraft.client.render.RenderLayer.getEntityCutoutNoCull(StretcherMeshes.MATERIAL)),
                        light, 1, 1, 1, 1, overlay);
                if ((pieces & 8) != 0) stretchers.snout(rig.head, 1, matrices, buffers, light);
                if ((pieces & 16) != 0) stretchers.tail(rig.body, TailDeformation.joints(rig), 1, matrices, buffers, light);
            } else if ((pieces & NECK) != 0) {
                matrices.push(); head.rotate(matrices); neck.render(matrices, buffers, light); matrices.pop();
            }
        }
    }
}
