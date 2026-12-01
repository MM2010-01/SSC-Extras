package sscextras.client;

import java.util.*;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.RotationAxis;
import sscextras.entities.golem.Golem;
import sscextras.mixin.CarvedAnimalParts;
import sscextras.mixin.PetrificationModelChildrenAccessor;

/** Attach the Guardian socket to the posed torso of a carved body. */
public final class CarvedSocketRenderer {
    private static final List<String> TORSO_NAMES = List.of("upper_body", "body", "torso", "bone", "cube");
    private static final Map<EntityModel<?>, Optional<Mount>> MODELS = new WeakHashMap<>();
    private static Pass current;
    private CarvedSocketRenderer() {}

    public interface Joint {
        ModelPart carvedParent();
        void carvedParent(ModelPart parent);
    }
    private record Mount(ModelPart joint, MatrixStack.Entry fit) {}
    private static final class Pass {
        final EntityModel<?> model;
        Optional<Mount> mount;
        MatrixStack socketPose;
        Pass(EntityModel<?> model) {
            this.model = model;
        }
    }

    public static void render(LivingEntity entity, EntityModel<?> model, VertexConsumerProvider buffers, int light, float alpha, Runnable nativeRender) {
        if (!CarvedRendering.stone(entity)) { nativeRender.run(); return; }
        var previous = current;
        var pass = new Pass(model);
        current = pass;
        try { nativeRender.run(); } finally { current = previous; }
        if (pass.socketPose != null) draw(entity, pass.socketPose, buffers, light, alpha);
    }

    public static void joint(ModelPart part, MatrixStack matrices) {
        var pass = current;
        if (pass == null || pass.socketPose != null || !part.visible || part.hidden) return;
        if (pass.mount == null) {
            // Some native models expose their root only while drawing.
            pass.mount = MODELS.computeIfAbsent(pass.model, model -> fit(torso(model, part)));
        }
        var mount = pass.mount.orElse(null);
        if (mount != null && mount.joint == part) pass.socketPose = socketPose(matrices.peek(), mount.fit);
    }

    static MatrixStack socketPose(MatrixStack.Entry torso, MatrixStack.Entry fit) {
        var pose = new MatrixStack();
        pose.peek().getPositionMatrix().set(torso.getPositionMatrix()).mul(fit.getPositionMatrix());
        pose.peek().getNormalMatrix().set(torso.getNormalMatrix()).mul(fit.getNormalMatrix());
        return pose;
    }

    static void draw(LivingEntity entity, MatrixStack pose, VertexConsumerProvider buffers, int light, float alpha) {
        var body = Golem.of(CarvedRendering.physical(entity));
        if (body != null) GuardianMesh.get(3).renderSocket(pose, buffers, light, body.corePresent(), alpha);
    }

    private static ModelPart torso(EntityModel<?> model, ModelPart firstRenderedPart) {
        if (model instanceof BipedEntityModel<?> biped) return biped.body;
        if (model instanceof AnimalModel<?> animal) {
            var parts = ((CarvedAnimalParts)(Object)animal).carvedBodyParts();
            var iter = parts.iterator();
            if (!iter.hasNext()) return null;
            var torso = iter.next();
            if (model instanceof WolfEntityModel<?>) {
                for (var part : parts) {
                    var rest = part.getDefaultTransform();
                    if (rest.pitch > 1 && rest.pivotZ < torso.getDefaultTransform().pivotZ) torso = part;
                }
            }
            return torso;
        }
        var root = firstRenderedPart;
        if (model instanceof SinglePartEntityModel<?> single) root = single.getPart();
        else while (((Joint)(Object)root).carvedParent() != null) root = ((Joint)(Object)root).carvedParent();
        var torso = namedTorso(root);
        return torso == null ? root : torso;
    }

    private static Optional<Mount> fit(ModelPart torso) {
        var chest = solid(torso);
        if (chest == null) return Optional.empty();
        var b = largest(chest);
        float x = (b.minX + b.maxX) / 2;
        float height = b.maxY - b.minY;
        float size = Math.min((b.maxX - b.minX) * .37f, height * .46f);
        if (size <= 0) return Optional.empty();
        // On a pitched animal chest its local +Z face is the top between its shoulders.
        var fit = Math.abs(chest.getDefaultTransform().pitch) > 1
                ? socket(x, (b.minY + b.maxY) / 2, b.maxZ + .04f, 180, size)
                : socket(x, b.minY + height * .4f, b.minZ - .04f, 0, size);
        return Optional.of(new Mount(chest, fit));
    }

    static MatrixStack.Entry socket(float x, float y, float z, float pitch, float size) {
        var frame = new MatrixStack();
        frame.translate(x/16, y/16, z/16);
        if (pitch != 0) frame.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitch));
        frame.scale(size/16, size/16, size/16);
        return frame.peek();
    }

    private static Map<String,ModelPart> children(ModelPart part) { return ((PetrificationModelChildrenAccessor)(Object)part).petrificationChildren(); }
    private static ModelPart namedTorso(ModelPart part) {
        var parts = children(part);
        for (String name : TORSO_NAMES) if (parts.containsKey(name)) return parts.get(name);
        for (var child : parts.values()) {
            var match = namedTorso(child);
            if (match != null) return match;
        }
        return null;
    }
    private static ModelPart.Cuboid largest(ModelPart part) {
        return ((PetrificationModelChildrenAccessor)(Object)part).carvedCuboids().stream().max(Comparator.comparingDouble(
                c -> (c.maxX-c.minX)*(c.maxY-c.minY)*(c.maxZ-c.minZ))).orElse(null);
    }
    private static ModelPart solid(ModelPart part) {
        if (part==null || largest(part)!=null) return part;
        for (var child : children(part).values()) { var solid = solid(child); if (solid != null) return solid; }
        return null;
    }
}
