package sscextras.client;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import sscextras.items.goggles.HypnoGoggles;

public final class HypnoGogglesFeatureRenderer extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {
    private final java.util.IdentityHashMap<Object, org.joml.Vector3f[]> skulls = new java.util.IdentityHashMap<>();
    public HypnoGogglesFeatureRenderer(PlayerEntityRenderer renderer) { super(renderer); }
    @Override public void render(MatrixStack matrices, VertexConsumerProvider buffers, int light, AbstractClientPlayerEntity player,
            float limbAngle, float limbDistance, float delta, float age, float yaw, float pitch) {
        var model = getContextModel();
        if (!model.head.visible || player.isInvisible() || player.isSpectator() || DrakeCameraControl.firstPersonDrake(player)) return;
        var stack = HypnoGoggles.worn(player, true);
        if (stack.isEmpty()) return;
        matrices.push();
        float extension = 0;
        if (model instanceof DrakeGolemPlayerModel golem) {
            var skull = skulls.computeIfAbsent(golem, key -> RiggedMesh.bounds(golem.mesh().bones.get("bipedHead").parts().subList(1, 3)));
            golem.transform(matrices, "bipedHead");
            HypnoGogglesModel.fitSkull(matrices, skull[0], skull[1]);
        } else if (model instanceof GuardianPlayerModel guardian) {
            var skull = skulls.computeIfAbsent(guardian.mesh(), key -> guardian.mesh().skullBounds());
            guardian.transform(matrices, "bipedHead");
            HypnoGogglesModel.fitSkull(matrices, skull[0], skull[1]);
        } else {
            extension = HypnoGogglesModel.fitPlayerHead(matrices, model, player);
        }
        HypnoGogglesModel.render(matrices, buffers, light, stack, extension);
        matrices.pop();
    }
}
