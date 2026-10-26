package sscextras.client.bodymorph;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;

/** A client shape supplies its own native joints/deformation, with optional mesh drawing on those same joints. */
public interface BodyMorphDeformation {
    void add(ModelData data, boolean slim);
    /** Undo this provider's previous root offset before native pose evaluation or a repeated apply. */
    default void reset(PlayerEntityModel<?> model) { }
    void apply(PlayerEntityModel<?> model, PlayerEntity player);
    /** Skin surfaces drawn in the native body pass, including spectator heads and translucent/outline layers. */
    default void renderSurface(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack matrices,
                               VertexConsumer vertices, int light, int overlay, float red, float green, float blue, float alpha) { }
    default void render(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack matrices,
                        VertexConsumerProvider buffers, int light, float delta, Identifier skinTexture) { }
}
