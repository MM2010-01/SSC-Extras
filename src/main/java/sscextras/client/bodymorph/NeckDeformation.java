package sscextras.client.bodymorph;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.*;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sscextras.entities.player.bodymorph.*;
import sscextras.client.PetrificationModelPose;
import sscextras.items.morph.Stretchers;

/** Four actual shoulder/neck joints and the existing head share every neck boundary.
 * Geometry is retained at resource lifetime; growth/pose only update joint transforms. */
public final class NeckDeformation implements BodyMorphDeformation {
    public static final String PREFIX = "ssc_morph_neck_";
    private static final float[] HEAD_INFLUENCE = {0, .28f, .58f, .82f};
    private final Map<PlayerEntityModel<?>, Vector3f> offsets = new WeakHashMap<>();
    @Override public void add(ModelData data, boolean slim) {
        for (int i = 0; i < HEAD_INFLUENCE.length; i++) data.getRoot().getChild("body").addChild(PREFIX + i,
                ModelPartBuilder.create(), ModelTransform.NONE);
    }
    public static float renderAmount(PlayerEntity player) {
        return PetrificationModelPose.parameter("neck/growth", NeckMorph.amount(player));
    }
    public static boolean fitted(PlayerEntity player) {
        return Stretchers.NECK.equipped(player).stream().anyMatch(worn -> Stretchers.NECK.visible(player, worn));
    }
    private static boolean firstPersonHead(PlayerEntity player) {
        return sscextras.client.DrakeCameraControl.firstPersonBody(player);
    }
    public static boolean usesBraceRig(PlayerEntityModel<?> model, PlayerEntity player) {
        return Stretchers.originalBody(player) && model.body.hasChild(PREFIX + 0);
    }
    private static boolean attachmentVisible(PlayerEntityModel<?> model, PlayerEntity player) {
        return !firstPersonHead(player) && model.body.visible && model.head.visible && model.body.hasChild(PREFIX + 0);
    }
    public static boolean visible(PlayerEntityModel<?> model, PlayerEntity player) {
        return renderAmount(player) > 0 && attachmentVisible(model,player);
    }
    @Override public void reset(PlayerEntityModel<?> model) {
        var previous = offsets.remove(model);
        if (previous != null) {
            model.head.pivotX -= previous.x; model.head.pivotY -= previous.y; model.head.pivotZ -= previous.z;
            model.hat.copyTransform(model.head);
        }
    }
    @Override public void apply(PlayerEntityModel<?> model, PlayerEntity player) {
        reset(model);
        if (!model.body.hasChild(PREFIX + 0)) return;
        float amount = renderAmount(player);
        boolean braced = usesBraceRig(model,player) && fitted(player);
        for (int i = 0; i < HEAD_INFLUENCE.length; i++) {
            var joint = model.body.getChild(PREFIX + i); joint.resetTransform(); joint.visible = amount > 0 || braced;
            joint.xScale = joint.yScale = joint.zScale = 1;
        }
        if (amount <= 0 && !braced) return;
        var offset = new Vector3f(0, -NeckMorph.rise(player) * amount, -NeckMorph.forward(player) * amount);
        // Native upright swimming rotates the complete model; an already
        // quadrupedal body keeps its own horizontal frame.
        float horizontal = sscextras.entities.player.PlayerStance.genericQuadruped(player) ? 0
                : player.isFallFlying() ? 1 : player.getLeaningPitch(1);
        offset.lerp(new Vector3f(0, -5.2f * amount, 0), horizontal);
        // The upright swim renderer turns the complete rig by a quarter turn.
        // Keep this long muzzle looking along the swim direction instead of
        // leaving the supported head pointing vertically into the pool floor.
        if (horizontal > 0 && amount > 0) model.head.pitch = MathHelper.lerp(horizontal,
                player.getPitch() * MathHelper.RADIANS_PER_DEGREE, -MathHelper.HALF_PI);
        model.head.pivotX += offset.x; model.head.pivotY += offset.y; model.head.pivotZ += offset.z;
        offsets.put(model, offset);
        model.hat.copyTransform(model.head);
        poseJoints(model, amount);
        for (int i = 0; i < HEAD_INFLUENCE.length; i++)
            PetrificationModelPose.joint("body_morph/neck_v2/" + i, model.body.getChild(PREFIX + i));
    }
    /** Shared saved neck binding for a posed body/head, including hollow animated equipment. */
    public static void poseJoints(PlayerEntityModel<?> model, float amount) {
        var pose = new MatrixStack(); model.body.rotate(pose);
        var body = new Matrix4f(pose.peek().getPositionMatrix());
        var inverse = new Matrix4f(body).invert();
        pose = new MatrixStack(); model.head.rotate(pose);
        var head = pose.peek().getPositionMatrix();
        var bodyRotation = new Quaternionf().setFromUnnormalized(body);
        var headRotation = new Quaternionf().setFromUnnormalized(head);
        var inverseRotation = new Quaternionf(bodyRotation).invert();
        var frame = StretcherMeshes.at("neck", amount);
        var headRest = frame.pivot("neck_4");
        for (int i = 0; i < HEAD_INFLUENCE.length; i++) {
            var joint = model.body.getChild(PREFIX + i);
            float along = HEAD_INFLUENCE[i];
            var rest = frame.pivot("neck_" + i);
            // Both endpoints consume the saved rest section. At neutral aim
            // these transforms reproduce the approved mesh without re-sculpting it.
            var position = body.transformPosition(new Vector3f(rest)).lerp(
                    head.transformPosition(new Vector3f(rest).sub(headRest)), along);
            inverse.transformPosition(position).mul(16); joint.setPivot(position.x, position.y, position.z);
            // Quaternion interpolation takes the short arc even when SSC's
            // equivalent aim is reported as a complete revolution. Match native
            // ZYX with matrix extraction, as in the authored player model adapter.
            var rotation = new Quaternionf(inverseRotation).mul(new Quaternionf(bodyRotation).slerp(headRotation, along));
            var angles = new Matrix4f().rotation(rotation).getEulerAnglesZYX(new Vector3f());
            joint.setAngles(angles.x, angles.y, angles.z);
        }
    }
    /** The last boundary belongs to the actual head, including its native aim and jaw descendants. */
    public static MatrixStack.Entry[] matrices(PlayerEntityModel<?> model, MatrixStack matrices) {
        var entries = new MatrixStack.Entry[HEAD_INFLUENCE.length + 1];
        // Renderers can recycle popped entries on the next push. Each skin binding needs
        // its own live transform until all neck vertices and attachments have consumed it.
        var pose = new MatrixStack();
        copyFrame(matrices.peek(), pose.peek());
        model.body.rotate(pose);
        var torso = pose.peek();
        for (int i = 0; i < HEAD_INFLUENCE.length; i++) {
            pose.push();
            copyFrame(torso, pose.peek());
            model.body.getChild(PREFIX + i).rotate(pose);
            entries[i] = pose.peek();
        }
        pose.push();
        copyFrame(matrices.peek(), pose.peek());
        model.head.rotate(pose);
        entries[HEAD_INFLUENCE.length] = pose.peek();
        return entries;
    }
    private static void copyFrame(MatrixStack.Entry from, MatrixStack.Entry to) {
        to.getPositionMatrix().set(from.getPositionMatrix());
        to.getNormalMatrix().set(from.getNormalMatrix());
    }
    /** Rigid middle cuff and its rail ends follow the posed neck tangent on all fours. */
    public static MatrixStack.Entry[] gearMatrices(PlayerEntityModel<?> model, PlayerEntity player, MatrixStack matrices) {
        float quad = PetrificationModelPose.parameter("neck/cuff_quad",
                sscextras.entities.player.PlayerStance.genericQuadruped(player) ? 1 : 0);
        return gearMatrices(model, renderAmount(player), quad, matrices);
    }
    public static MatrixStack.Entry[] gearMatrices(PlayerEntityModel<?> model, float amount, float quad, MatrixStack matrices) {
        var entries = matrices(model, matrices);
        if (quad == 0) return entries;
        var frame = StretcherMeshes.at("neck", amount);
        var lower = entries[1].getPositionMatrix().transformPosition(
                frame.pivot("neck_section_1").sub(frame.pivot("neck_1")));
        var upper = entries[3].getPositionMatrix().transformPosition(
                frame.pivot("neck_section_3").sub(frame.pivot("neck_3")));
        var direction = new Matrix4f(entries[2].getPositionMatrix()).invert().transformDirection(upper.sub(lower));
        if (direction.lengthSquared() < 1.0e-8f) return entries;
        var center = frame.pivot("cuff_center");
        var normal = frame.pivot("cuff_normal").sub(center).normalize();
        var rotation = new Quaternionf().rotationTo(normal, direction.normalize());
        center.sub(frame.pivot("neck_2"));
        // Postmultiply only gear binding 2. The skin keeps its approved section
        // transforms, and every rail endpoint attached to this cuff moves with it.
        var entry = entries[2];
        entry.getPositionMatrix().translate(center).rotate(rotation).translate(-center.x,-center.y,-center.z);
        entry.getNormalMatrix().rotate(rotation);
        return entries;
    }
    /** Position an alternate support in the cuff frame; return opening/height half sizes in model pixels. */
    public static Vector3f fitMiddleSupport(PlayerEntityModel<?> model, PlayerEntity player, MatrixStack matrices) {
        var frame = StretcherMeshes.at("neck", renderAmount(player));
        var entry = gearMatrices(model, player, matrices)[2];
        copyFrame(entry, matrices.peek());
        var center = frame.pivot("cuff_center");
        var local = new Vector3f(center).sub(frame.pivot("neck_2"));
        matrices.translate(local.x, local.y, local.z);
        matrices.multiply(new Quaternionf().rotationTo(new Vector3f(0,-1,0), frame.pivot("cuff_normal").sub(center).normalize()));
        return new Vector3f(frame.pivot("cuff_inner_side").distance(center),
                frame.pivot("cuff_outer_top").distance(center), frame.pivot("cuff_inner_front").distance(center)).mul(16);
    }
    @Override public void renderSurface(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack matrices,
            VertexConsumer vertices, int light, int overlay, float red, float green, float blue, float alpha) {
        float amount = renderAmount(player);
        if (!visible(model, player)) return;
        StretcherMeshes.at("neck", amount).emit("neck", 0, matrices, matrices(model, matrices), vertices,
                light, red, green, blue, alpha, overlay);
    }
    @Override public void render(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack matrices,
            VertexConsumerProvider buffers, int light, float delta, Identifier skinTexture) {
        float amount = renderAmount(player);
        if (!usesBraceRig(model,player) || !attachmentVisible(model,player) || !fitted(player)) return;
        StretcherMeshes.at("neck", amount).emit("gear", 1, matrices, gearMatrices(model, player, matrices),
                buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(StretcherMeshes.MATERIAL)), light, 1, 1, 1, 1, OverlayTexture.DEFAULT_UV);
    }
}
