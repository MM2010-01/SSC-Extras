package sscextras.client;

import java.util.IdentityHashMap;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.onixary.shapeShifterCurseFabric.render.form_render.*;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.*;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import sscextras.items.goggles.HypnoGoggles;

/** SSC replacement heads use the same headset, fitted to the skull on its native animated bone. */
public final class HypnoGogglesFormLayer extends GeoRenderLayer<FormAnimatable> {
    private final FormRenderer renderer;
    record Fit(Vector3f[] skull, float forward) { }
    private final IdentityHashMap<GeoBone, Fit> fits = new IdentityHashMap<>();
    public HypnoGogglesFormLayer(FormRenderer renderer) { super(renderer); this.renderer = renderer; }
    @Override public void renderForBone(MatrixStack matrices, FormAnimatable form, GeoBone bone, RenderLayer layer,
            VertexConsumerProvider buffers, VertexConsumer vertices, float delta, int light, int overlay) {
        if (!renderer.realModel.Hidden_Head || !bone.getName().equals("bipedHead") || bone.isHidden() || light == 0x7ffffffe
                || form.e == null || form.e.isInvisible() || form.e.isSpectator() || DrakeCameraControl.firstPersonDrake(form.e)) return;
        var stack = HypnoGoggles.worn(form.e, true);
        if (stack.isEmpty()) return;
        var fit = fits.computeIfAbsent(bone, HypnoGogglesFormLayer::fitBone);
        if (fit == null) return;
        var bounds = fit.skull();
        float depth = bounds[1].z-bounds[0].z;
        float height = bounds[1].y-bounds[0].y;
        float vertical = height < (bounds[1].x-bounds[0].x)*.8f ? .75f : 1;
        float extension = Math.max(0, (fit.forward() - bounds[1].z)/(depth*2));
        matrices.push();
        matrices.translate((bounds[0].x+bounds[1].x)/2, bounds[0].y+height*(1-vertical), (bounds[0].z+bounds[1].z)/2);
        matrices.scale((bounds[1].x-bounds[0].x)*2, -height*vertical*2, -depth*2);
        HypnoGogglesModel.render(matrices, buffers, light, stack, extension);
        matrices.pop(); buffers.getBuffer(layer);
    }
    static Fit fitBone(GeoBone bone) {
        Vector3f[] best = null; float volume = 0;
        float forward = Float.NEGATIVE_INFINITY;
        // The main skull cube, excluding separate ears, horns and muzzle ornaments.
        for (var cube : bone.getCubes()) {
            var bounds = cubeBounds(cube);
            var min = bounds[0]; var max = bounds[1];
            float size = (max.x-min.x)*(max.y-min.y)*(max.z-min.z);
            forward = Math.max(forward, max.z);
            if (size > volume) { volume = size; best = new Vector3f[]{min,max}; }
        }
        return best == null ? null : new Fit(best, forward);
    }
    static Vector3f[] cubeBounds(GeoCube cube) {
        var min = new Vector3f(Float.POSITIVE_INFINITY); var max = new Vector3f(Float.NEGATIVE_INFINITY);
        for (var quad : cube.quads()) if (quad != null) for (var vertex : quad.vertices()) {
            var pivot = cube.pivot(); var rotation = cube.rotation();
            var p = new Vector3f(vertex.position()).sub((float)pivot.x/16,(float)pivot.y/16,(float)pivot.z/16)
                    .rotateX((float)rotation.x).rotateY((float)rotation.y).rotateZ((float)rotation.z)
                    .add((float)pivot.x/16,(float)pivot.y/16,(float)pivot.z/16);
            min.min(p); max.max(p);
        }
        return new Vector3f[]{min,max};
    }
}
