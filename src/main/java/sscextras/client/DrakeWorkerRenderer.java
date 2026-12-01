package sscextras.client;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import sscextras.entities.golem.DrakeWorkerEntity;

/** The resident uses the same cached 28-joint body and gait as the player form. */
public final class DrakeWorkerRenderer extends EntityRenderer<DrakeWorkerEntity> {
    private final DrakeGolemPlayerModel model = new DrakeGolemPlayerModel();
    public DrakeWorkerRenderer(EntityRendererFactory.Context context) { super(context); shadowRadius = .8f; }
    @Override public Identifier getTexture(DrakeWorkerEntity entity) {
        return DrakeGolemPlayerModel.texture(entity.weathered(), !entity.resting() && entity.powered(), false);
    }
    @Override public void render(DrakeWorkerEntity entity, float yaw, float delta, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - MathHelper.lerpAngleDegrees(delta, entity.prevBodyYaw, entity.bodyYaw)));
        matrices.scale(-1, -1, 1); matrices.translate(0, -1.501, 0);
        model.renderResident(entity, delta, matrices, buffers, light);
        matrices.pop(); super.render(entity, yaw, delta, matrices, buffers, light);
    }
}
