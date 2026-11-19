package sscextras.client;

import java.io.IOException;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import sscextras.items.goggles.HypnoGoggles;

/** Saved Blockbench quads are loaded once per resource reload, then follow the real head joint. */
public final class HypnoGogglesModel {
    private static final RiggedMesh[] MESHES = new RiggedMesh[2];
    private static final Identifier[] SPRITES = {
            new Identifier("ssc-extras", "goggles/int_drain_goggles"),
            new Identifier("ssc-extras", "goggles/cursed_int_drain_goggles")};
    private static final Identifier GLASS = new Identifier("ssc-extras", "textures/entity/goggles/inactive_visor.png");
    public static void clear() { java.util.Arrays.fill(MESHES, null); }
    /** Fit retained headset geometry to the same saved skull bounds used by the current body. */
    public static void fitSkull(MatrixStack matrices, org.joml.Vector3f min, org.joml.Vector3f max) {
        matrices.translate((min.x+max.x)/2, max.y, (min.z+max.z)/2);
        matrices.scale((max.x-min.x)*2, (max.y-min.y)*2, (max.z-min.z)*2);
    }
    /** Native head attachment shared by worn goggles and the pedestal's fitting prop. */
    public static float fitPlayerHead(MatrixStack matrices,
            net.minecraft.client.render.entity.model.PlayerEntityModel<?> model,
            net.minecraft.entity.player.PlayerEntity player) {
        model.head.rotate(matrices);
        float growth = sscextras.client.bodymorph.SnoutDeformation.renderAmount(player);
        if (growth > 0) {
            var frame = sscextras.client.bodymorph.StretcherMeshes.at("snout", growth);
            fitSkull(matrices, frame.pivot("skull_min"), frame.pivot("skull_max"));
            return 0;
        }
        // Native Earthen Drake stages keep their existing head and saved snout clearances.
        return switch (sscextras.entities.drakes.EarthenDrake.stage(player)) {
            case 0 -> .06f; case 1 -> .13f; case 2 -> .26f; default -> 0;
        };
    }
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
