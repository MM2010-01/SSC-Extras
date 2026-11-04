package sscextras.client;

import java.io.IOException;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import sscextras.goggles.HypnoGoggles;

/** Saved Blockbench quads are loaded once per resource reload, then follow the real head joint. */
public final class HypnoGogglesModel {
    private static final RiggedMesh[] MESHES = new RiggedMesh[2];
    private static final Identifier[] SPRITES = {
            new Identifier("ssc-extras", "goggles/int_drain_goggles"),
            new Identifier("ssc-extras", "goggles/cursed_int_drain_goggles")};
    private static final Identifier GLASS = new Identifier("ssc-extras", "textures/entity/goggles/inactive_visor.png");
    public static void clear() { java.util.Arrays.fill(MESHES, null); }
    public static void render(MatrixStack matrices, VertexConsumerProvider buffers, int light, ItemStack stack, float extension) {
        boolean cursed = stack.isOf(HypnoGoggles.CURSED);
        boolean powered = HypnoGoggles.powered(stack);
        int index = cursed ? 1 : 0;
        if (MESHES[index] == null) {
            String name = (cursed ? "cursed_" : "") + "int_drain_goggles";
            try { MESHES[index] = RiggedMesh.load(new Identifier("ssc-extras", "goggles/" + name + ".json"),
                    new Identifier("ssc-extras", "textures/entity/goggles/")); }
            catch (IOException exception) { throw new IllegalStateException("Missing hypno headset model", exception); }
        }
        var mesh = MESHES[index];
        var sprite = powered ? MinecraftClient.getInstance().getSpriteAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE).apply(SPRITES[index]) : null;
        for (var bone : mesh.bones.values()) {
            matrices.push();
            boolean visor = bone.name().equals("visor");
            if (visor) {
                // Extend the continuous shell from its fixed headphone join.
                matrices.translate(0, 0, -1.4f/16);
                matrices.scale(1, 1, 1 + extension/(3.77f/16));
                matrices.translate(0, 0, 1.4f/16);
            }
            for (var part : bone.parts()) {
                var texture = visor ? powered ? SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE : GLASS : mesh.textures[part.texture()];
                var layer = visor && !powered ? RenderLayer.getEntityTranslucent(texture) : RenderLayer.getEntityCutoutNoCull(texture);
                RiggedMesh.emit(part, matrices, null, buffers.getBuffer(layer),
                        light, 1, 1, 1, 1, OverlayTexture.DEFAULT_UV, visor ? sprite : null);
            }
            matrices.pop();
        }
    }
}
