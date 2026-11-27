package sscextras.client;

import java.util.*;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.*;

/** Cached fits of the Guardian's existing ornaments to the Drake's actual neck, wrist and hock joints. */
public final class DrakeGolemRestraints {
    private record Fit(String joint, String mesh, Vector3f center, Quaternionf rotation, float xScale, float zScale) { }
    private final Map<String, Fit> fits = new LinkedHashMap<>();
    public DrakeGolemRestraints(DrakeGolemPlayerModel model) {
        for (String side : List.of("left", "right")) {
            add(model, side + "_forearm", side + "_front_paw", .68f, "display/wrist", .134f);
            add(model, side + "_hock", side + "_hind_paw", .5f, "display/ankle", .154f);
        }
        // Above the rear neck spines, so the collar fits the neck rather than their outer tips.
        add(model, "neck", "bipedHead", .8f, "display/collar", .254f);
    }
    private void add(DrakeGolemPlayerModel model, String joint, String end, float along, String mesh, float inner) {
        var start = model.rest(joint); var last = model.rest(end);
        var center = new Vector3f(start).lerp(last, along);
        var rotation = new Quaternionf().rotationTo(new Vector3f(0,1,0), new Vector3f(last).sub(start).normalize());
        var inverse = new Quaternionf(rotation).conjugate();
        float halfX = 0, halfZ = 0;
        // Slice the authored quads once during model construction. Rendering only applies joint transforms.
        for (var part : model.mesh().bones.get(joint).parts()) {
            var vertices = part.vertices();
            for (int quad = 0; quad < vertices.length; quad += 32) for (int edge = 0; edge < 4; edge++) {
                int a = quad + edge * 8, b = quad + (edge + 1) % 4 * 8;
                var from = new Vector3f(vertices[a],vertices[a+1],vertices[a+2]).sub(center).rotate(inverse);
                var to = new Vector3f(vertices[b],vertices[b+1],vertices[b+2]).sub(center).rotate(inverse);
                for (float plane : new float[]{-.055f,0,.055f}) {
                    if ((from.y-plane)*(to.y-plane) > 0 || java.lang.Math.abs(to.y-from.y) < .00001f) continue;
                    var point = new Vector3f(from).lerp(to,(plane-from.y)/(to.y-from.y));
                    halfX = java.lang.Math.max(halfX,java.lang.Math.abs(point.x)); halfZ = java.lang.Math.max(halfZ,java.lang.Math.abs(point.z));
                }
            }
        }
        if (halfX == 0 || halfZ == 0) throw new IllegalStateException("Missing ornament fit surface " + joint);
        fits.put(joint,new Fit(joint,mesh,center,rotation,(halfX+.012f)/inner,(halfZ+.012f)/inner));
    }
    public void render(DrakeGolemPlayerModel model, int equipment, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        for (var fit : fits.values()) {
            int flag = fit.joint.equals("neck") ? 4 : fit.joint.endsWith("forearm") ? 1 : 2;
            if ((equipment & flag) != 0) render(model,fit,matrices,buffers,light);
        }
    }
    public void hand(DrakeGolemPlayerModel model, boolean left, int equipment, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        if ((equipment & 1) != 0) render(model,fits.get((left?"left":"right")+"_forearm"),matrices,buffers,light);
    }
    private void render(DrakeGolemPlayerModel model, Fit fit, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        render(model, fit, matrices, buffers, light, 1, 1);
    }
    public void fitCollar(DrakeGolemPlayerModel model, float ticks, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        float slide = FarmFittingPose.fittingSlide(ticks * .6f);
        render(model, fits.get("neck"), matrices, buffers, light, slide, FarmFittingPose.fittingClosure(slide));
    }
    private void render(DrakeGolemPlayerModel model, Fit fit, MatrixStack matrices, VertexConsumerProvider buffers, int light,
            float slide, float closure) {
        matrices.push(); model.transform(matrices,fit.joint);
        matrices.translate(0, -.12f * (1 - slide), -.85f * (1 - slide));
        matrices.translate(fit.center.x,fit.center.y,fit.center.z); matrices.multiply(fit.rotation);
        float opening = 1 + .65f * (1 - closure);
        matrices.scale(fit.xScale * opening,1,fit.zScale * opening); matrices.translate(0,-.045,0);
        GuardianAdornmentMesh.render(fit.mesh,matrices,buffers,light); matrices.pop();
    }
}
