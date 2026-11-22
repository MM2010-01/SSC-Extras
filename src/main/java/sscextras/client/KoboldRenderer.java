package sscextras.client;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import sscextras.entities.kobold.KoboldEntity;

public final class KoboldRenderer extends EntityRenderer<KoboldEntity> {
    private final KoboldPlayerModel model = new KoboldPlayerModel();
    public KoboldRenderer(EntityRendererFactory.Context context) { super(context); shadowRadius=.32f; }
    @Override public Identifier getTexture(KoboldEntity entity) { return KoboldTextures.atlas(entity.palette(),entity.physique()); }
    @Override protected boolean hasLabel(KoboldEntity entity) { return entity==dispatcher.targetedEntity || super.hasLabel(entity); }
    @Override public void render(KoboldEntity entity,float yaw,float delta,MatrixStack matrices,VertexConsumerProvider buffers,int light) {
        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180-MathHelper.lerpAngleDegrees(delta,entity.prevBodyYaw,entity.bodyYaw)));
        matrices.scale(-1,-1,1); matrices.translate(0,-1.501,0);
        if (!entity.isInvisible()) model.renderResident(entity,delta,matrices,buffers,light);
        matrices.pop();
        super.render(entity,yaw,delta,matrices,buffers,light);
    }
}
