package sscextras.client;

import java.io.IOException;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Saved Blockbench quads are loaded once per resource reload, then follow the real head joint. */
public final class HypnoGogglesModel {
    private static final RiggedMesh[] MESHES = new RiggedMesh[2];
    private static final Identifier[] SPRITES = {
            new Identifier("ssc-extras", "goggles/int_drain_goggles"),
            new Identifier("ssc-extras", "goggles/cursed_int_drain_goggles")};
    public static void clear() { java.util.Arrays.fill(MESHES, null); }
    public static void render(MatrixStack matrices, VertexConsumerProvider buffers, int light, boolean cursed) {
        render(matrices, buffers, light, cursed, 0);
    }
    public static void render(MatrixStack matrices, VertexConsumerProvider buffers, int light, boolean cursed, float extension) {
        int index = cursed ? 1 : 0;
        if (MESHES[index] == null) {
            String name = (cursed ? "cursed_" : "") + "int_drain_goggles";
            try { MESHES[index] = RiggedMesh.load(new Identifier("ssc-extras", "goggles/" + name + ".json"),
                    new Identifier("ssc-extras", "textures/entity/goggles/")); }
            catch (IOException exception) { throw new IllegalStateException("Missing hypno headset model", exception); }
        }
        var mesh = MESHES[index];
        var sprite = MinecraftClient.getInstance().getSpriteAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE).apply(SPRITES[index]);
        for (var bone : mesh.bones.values()) {
            matrices.push();
            if (bone.name().equals("visor")) {
                // Extend the continuous shell from its fixed headphone join.
                matrices.translate(0, 0, -1.4f/16);
                matrices.scale(1, 1, 1 + extension/(3.77f/16));
                matrices.translate(0, 0, 1.4f/16);
            }
            for (var part : bone.parts())
                RiggedMesh.emit(part, matrices, null, buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE)),
                        light, 1, 1, 1, 1, OverlayTexture.DEFAULT_UV, sprite);
            matrices.pop();
        }
    }
}
