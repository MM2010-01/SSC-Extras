package sscextras.client;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.onixary.shapeShifterCurseFabric.render.form_render.FormAnimatable;
import net.onixary.shapeShifterCurseFabric.render.form_render.FormRenderer;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Attach the Guardian socket to SSC's replacement torso. */
public final class CarvedFormLayer extends GeoRenderLayer<FormAnimatable> {
    private final FormRenderer formRenderer;
    private final Map<GeoBone, Optional<MatrixStack.Entry>> sockets = new WeakHashMap<>();
    public CarvedFormLayer(FormRenderer renderer) { super(renderer); formRenderer = renderer; }

    @Override public void renderForBone(MatrixStack matrices, FormAnimatable form, GeoBone bone, RenderLayer layer,
            VertexConsumerProvider buffers, VertexConsumer vertices, float delta, int light, int overlay) {
        if (!bone.getName().equals("bipedBody") || !formRenderer.realModel.Hidden_Body || bone.isHidden()
                || light == 0x7ffffffe || form.e == null || form.e.isInvisible() || form.e.isSpectator()
                || !CarvedRendering.stone(form.e)) return;
        var socket = sockets.computeIfAbsent(bone, CarvedFormLayer::fit).orElse(null);
        if (socket == null) return;
        matrices.push();
        try {
            matrices.scale(1, -1, -1);
            var pose = CarvedSocketRenderer.socketPose(matrices.peek(), socket);
            CarvedSocketRenderer.draw(form.e, pose, buffers, light, 1);
        } finally { matrices.pop(); buffers.getBuffer(layer); }
    }

    private static Optional<MatrixStack.Entry> fit(GeoBone bone) {
        var fit = HypnoGogglesFormLayer.fitBone(bone);
        if (fit == null) return Optional.empty();
        var breast = fit.skull();
        float width = breast[1].x - breast[0].x;
        float height = breast[1].y - breast[0].y;
        boolean longBody = breast[1].z - breast[0].z > height * 1.2f;
        // On a long torso take the broad breast below the neck, clear of the spine.
        if (longBody) {
            for (var cube : bone.getCubes()) {
                var box = HypnoGogglesFormLayer.cubeBounds(cube);
                if (box[1].z > breast[1].z && box[1].x - box[0].x >= width * .68f
                        && box[1].y - box[0].y >= height * .7f) breast = box;
            }
        }
        var low = breast[0];
        var high = breast[1];
        float breastHeight = high.y - low.y;
        float y = longBody ? low.y + breastHeight * .09f : high.y - breastHeight * .4f;
        float size = Math.min((high.x - low.x) * .37f, breastHeight * .46f) * 16;
        if (size <= 0) return Optional.empty();
        return Optional.of(CarvedSocketRenderer.socket((low.x + high.x) * 8, -y * 16, -high.z * 16 - .04f, 0, size));
    }
}
