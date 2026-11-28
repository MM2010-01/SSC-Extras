package sscextras.client.bodymorph;

import java.util.*;
import net.minecraft.client.model.*;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ArmorItem;
import net.minecraft.util.Identifier;
import sscextras.entities.player.bodymorph.*;
import sscextras.client.*;

/** Approved front-growing Drake/Guardian claw, retained in the actual hand/foot joint frame. */
public final class ClawDeformation implements BodyMorphDeformation {
    private static RiggedMesh.Part claw;
    private static org.joml.Vector3f[] contactVertices;
    public static void clear() { claw = null; contactVertices = null; }
    @Override public void add(ModelData data, boolean slim) { }
    @Override public void apply(PlayerEntityModel<?> model, PlayerEntity player) { }
    @Override public void render(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack matrices,
            VertexConsumerProvider buffers, int light, float delta, Identifier skin) {
        if (!Claws.hasAdditions(player)) return;
        var roots = new ModelPart[]{model.leftArm, model.rightArm, model.leftLeg, model.rightLeg};
        var anatomy = BodyAnatomy.resolve(player);
        for (int i = 0; i < 4; i++) if (roots[i].visible && !NativeBodySurfaces.ownsLimb(player, BodyParts.PAWS.get(i)))
            vanilla(roots[i], player, i, anatomy, matrices, buffers, light);
    }
    public static void renderArm(ModelPart arm, AbstractClientPlayerEntity player, boolean left,
            MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        if (!Claws.hasAdditions(player) || player.isInvisible() || player.isSpectator()) return;
        vanilla(arm, player, left ? 0 : 1, BodyAnatomy.resolve(player), matrices, buffers, light);
    }
    private static void vanilla(ModelPart root, AbstractClientPlayerEntity player, int index, Map<Identifier, BodyAnatomy.View> anatomy,
            MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        if (covered(player, index)) return;
        var sites = Claws.growthSites(BodyParts.PAWS.get(index));
        for (int digit = 0; digit < sites.size(); digit++) {
            var view = anatomy.get(sites.get(digit));
            if (!added(view)) continue;
            matrices.push(); root.rotate(matrices);
            attach(root, player, index, digit, matrices);
            draw(player, view, matrices, buffers, light, OverlayTexture.DEFAULT_UV, 1, 1, 1, 1);
            matrices.pop();
        }
    }
    private static void attach(ModelPart root, PlayerEntity player, int index, int digit, MatrixStack matrices) {
        boolean hand = index < 2;
        if (TrainerLimbModel.active(player, hand) && root.hasChild("ssc_trainer_toe" + digit)) {
            TrainerLimbModel.joint(root,"toe" + digit).rotate(matrices);
            matrices.translate(0, 1.05f / 16, -2.35f / 16);
        } else {
            boolean slim = player instanceof AbstractClientPlayerEntity client && client.getModel().equals("slim");
            float center = hand ? (index == 0 ? 1 : -1) * (slim ? .5f : 1) : 0;
            // Match the starting toe-root row, even before toes exist. Keep the
            // three roots in the mold's channels instead of above its dividers.
            float spacing = hand && slim ? 1 : 1.45f;
            matrices.translate((center + (digit - 1) * spacing) / 16, (hand ? 9.48f : 11.48f) / 16, -1.85f / 16);
        }
    }
    /** Lowest actual claw surface in native model pixels, for the existing molded-paw contact solve. */
    public static float supportHeight(PlayerEntity player, ModelPart root, int index, Map<Identifier, BodyAnatomy.View> anatomy) {
        float lowest = Float.NEGATIVE_INFINITY;
        if (anatomy.isEmpty() || covered(player, index) || NativeBodySurfaces.ownsLimb(player, BodyParts.PAWS.get(index))) return lowest;
        var matrices = new MatrixStack(); root.rotate(matrices);
        var point = new org.joml.Vector3f();
        var sites = Claws.growthSites(BodyParts.PAWS.get(index));
        for (int digit = 0; digit < sites.size(); digit++) {
            var view = anatomy.get(sites.get(digit));
            if (!added(view)) continue;
            claw();
            matrices.push(); attach(root, player, index, digit, matrices);
            matrices.scale(view.growth(), view.growth(), view.growth());
            for (var vertex : contactVertices) {
                matrices.peek().getPositionMatrix().transformPosition(vertex, point);
                lowest = Math.max(lowest, point.y * 16);
            }
            matrices.pop();
        }
        return lowest;
    }
    public static boolean added(BodyAnatomy.View view) { return Claws.added(view); }
    private static boolean covered(PlayerEntity player, int index) {
        if (index < 2) return false;
        var boots = player.getEquippedStack(EquipmentSlot.FEET);
        return boots.getItem() instanceof ArmorItem && !sscextras.entities.player.MentalRequirements.morphscaleArmor(boots);
    }
    private static void draw(PlayerEntity player, BodyAnatomy.View view, MatrixStack matrices, VertexConsumerProvider buffers,
            int light, int overlay, float red, float green, float blue, float alpha) {
        var appearance = BodyPartMaterials.appearance(player, view.definition().id());
        if (appearance.dye() == null) appearance = new BodyMorphState.Appearance(0xf4e8cc, appearance.texture());
        var texture = BodyPartMaterials.texture(BodyPartMaterials.PLAIN, appearance);
        if (sscextras.entities.petrification.Petrification.poseLocked(player)) {
            texture = PetrificationClient.texture(texture); appearance = BodyMorphState.Appearance.NATURAL;
        }
        matrices.scale(view.growth(), view.growth(), view.growth());
        RiggedMesh.emit(claw(), matrices, null, buffers.getBuffer(BodyPartMaterials.layer(texture, alpha)), light,
                red * BodyPartMaterials.channel(appearance, 16), green * BodyPartMaterials.channel(appearance, 8),
                blue * BodyPartMaterials.channel(appearance, 0), alpha, overlay);
    }
    private static RiggedMesh.Part claw() {
        if (claw == null) {
            try {
                claw = RiggedMesh.load(BodyParts.id("models/body_morph/clawthorn.json"),
                        BodyParts.id("textures/body_morph/")).bones.get("claw").parts().get(0);
                var points = new LinkedHashSet<org.joml.Vector3f>();
                var vertices = claw.vertices();
                for (int i = 0; i < vertices.length; i += 8)
                    points.add(new org.joml.Vector3f(vertices[i], vertices[i + 1], vertices[i + 2]));
                contactVertices = points.toArray(org.joml.Vector3f[]::new);
            } catch (java.io.IOException error) {
                throw new IllegalStateException("Cannot load approved Clawthorn mesh", error);
            }
        }
        return claw;
    }
}
