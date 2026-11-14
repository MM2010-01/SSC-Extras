package sscextras.client;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;

/** Actual player-model lifecycle; never an additional body feature or invisibility layer. */
public abstract class AuthoredPlayerModel extends PlayerEntityModel<AbstractClientPlayerEntity> {
    public static final java.util.List<String> PLAYER_JOINTS = java.util.List.of("bipedBody", "bipedHead", "bipedLeftArm", "bipedRightArm", "bipedLeftLeg", "bipedRightLeg");
    protected AuthoredPlayerModel(ModelPart root) { super(root, false); }
    /** Bake native stuck-arrow/stinger volumes in the same local frame as an authored joint. */
    protected static ModelPart attachmentPart(java.util.List<RiggedMesh.Part> surfaces, org.joml.Vector3f pivot,
            org.joml.Quaternionf basis, org.joml.Vector3f scale) {
        var cubes = new java.util.ArrayList<ModelPart.Cuboid>();
        var inverse = new org.joml.Quaternionf(basis).conjugate();
        for (var surface : surfaces) {
            var min = new org.joml.Vector3f(Float.POSITIVE_INFINITY);
            var max = new org.joml.Vector3f(Float.NEGATIVE_INFINITY);
            var vertices = surface.vertices();
            for (int i = 0; i < vertices.length; i += 8) {
                var point = new org.joml.Vector3f(vertices[i], vertices[i + 1], vertices[i + 2])
                        .sub(pivot).rotate(inverse).div(scale).mul(16);
                min.min(point); max.max(point);
            }
            if (vertices.length == 0) continue;
            var size = new org.joml.Vector3f(max).sub(min);
            cubes.add(new ModelPart.Cuboid(0, 0, min.x, min.y, min.z, size.x, size.y, size.z,
                    0, 0, 0, false, 64, 64, java.util.Set.of()));
        }
        return new ModelPart(cubes, java.util.Map.of());
    }
    public abstract void prepare(AbstractClientPlayerEntity player, VertexConsumerProvider buffers);
    public void animate(float delta) { }
    public abstract void clear();
    public abstract void renderHand(MatrixStack matrices, int light, boolean left);
    public float renderScale() { return 1; }
    /** Stable named parts outside vanilla's twelve player parts, for common frozen-pose persistence. */
    public java.util.Map<String, ModelPart> poseJoints() { return java.util.Map.of(); }
    /** Adapt legacy saved joint frames after the shared frozen-pose owner restores every part. */
    public void onPoseRestored() { }
}
