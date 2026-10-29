package sscextras.client;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import sscextras.goggles.HypnoGoggles;

public final class HypnoGogglesFeatureRenderer extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {
    private final java.util.IdentityHashMap<Object, org.joml.Vector3f[]> skulls = new java.util.IdentityHashMap<>();
    public HypnoGogglesFeatureRenderer(PlayerEntityRenderer renderer) { super(renderer); }
    @Override public void render(MatrixStack matrices, VertexConsumerProvider buffers, int light, AbstractClientPlayerEntity player,
            float limbAngle, float limbDistance, float delta, float age, float yaw, float pitch) {
        var model = getContextModel();
        if (!model.head.visible || player.isInvisible() || player.isSpectator()) return;
        var stack = HypnoGoggles.worn(player, true);
        if (stack.isEmpty()) return;
        matrices.push();
        float extension = 0;
        if (model instanceof DrakeGolemPlayerModel golem) {
            var skull = skulls.computeIfAbsent(golem, key -> RiggedMesh.bounds(golem.mesh().bones.get("bipedHead").parts().subList(1, 3)));
            golem.transform(matrices, "bipedHead");
            fit(matrices, skull);
        } else if (model instanceof GuardianPlayerModel guardian) {
            var skull = skulls.computeIfAbsent(guardian.mesh(), key -> guardian.mesh().skullBounds());
            guardian.transform(matrices, "bipedHead");
            fit(matrices, skull);
        } else {
            model.head.rotate(matrices);
            int stage = sscextras.drake.EarthenDrake.stage(player);
            // These stages retain the native player head; clear their saved snout shells.
            extension = switch (stage) { case 0 -> .06f; case 1 -> .13f; case 2 -> .26f; default -> 0; };
        }
        HypnoGogglesModel.render(matrices, buffers, light, stack.isOf(HypnoGoggles.CURSED), extension);
        matrices.pop();
    }
    private static void fit(MatrixStack matrices, org.joml.Vector3f[] skull) {
        matrices.translate((skull[0].x + skull[1].x)/2, skull[1].y, (skull[0].z + skull[1].z)/2);
        matrices.scale((skull[1].x-skull[0].x)*2, (skull[1].y-skull[0].y)*2, (skull[1].z-skull[0].z)*2);
    }
}
