package sscextras.client.bodymorph;

import java.util.*;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.items.morph.Stretchers;
import sscextras.entities.player.training.TrainerMorphs;

/** Client-only dispatch. Register before model baking; every apply must also reset an inactive/shared model. */
public final class BodyMorphModels {
    public interface Surface {
        void sscExtras$reshaped(boolean active); boolean sscExtras$reshaped();
        void sscExtras$padTint(float tint); float sscExtras$padTint();
        void sscExtras$appearance(sscextras.entities.player.bodymorph.BodyMorphState.Appearance appearance);
        boolean sscExtras$renderMaterial(MatrixStack matrices, int light, int overlay, float red, float green, float blue, float alpha);
    }
    private static final Map<Identifier, BodyMorphDeformation> SHAPES = new LinkedHashMap<>();
    static {
        register(TrainerMorphs.SHAPE, new TrainerDeformation());
        register(Stretchers.SNOUT_SHAPE, new SnoutDeformation());
        register(Stretchers.NECK_SHAPE, new NeckDeformation());
        register(Stretchers.TAIL_SHAPE, new TailDeformation());
        register(sscextras.entities.player.bodymorph.PawPads.SHAPE, new PawPadDeformation());
        register(sscextras.entities.player.bodymorph.Claws.SHAPE, new ClawDeformation());
    }
    private BodyMorphModels() { }
    public static void register(Identifier shape, BodyMorphDeformation deformation) {
        if (SHAPES.putIfAbsent(shape, deformation) != null) throw new IllegalArgumentException("Duplicate morph deformation: " + shape);
    }
    /** Opt a player-owned model into morph joints; shared vanilla builders must stay unchanged. */
    public static ModelData add(ModelData data, boolean slim) {
        SHAPES.values().forEach(shape -> shape.add(data, slim));
        return data;
    }
    public static void reset(PlayerEntityModel<?> model) { SHAPES.values().forEach(shape -> shape.reset(model)); }
    /** Claim a native surface for the active provider; inactive providers must not revoke another shape's claim. */
    public static void claim(net.minecraft.client.model.ModelPart part) { ((Surface)(Object)part).sscExtras$reshaped(true); }
    public static void apply(PlayerEntityModel<?> model, PlayerEntity player) {
        // Shared model instances can render different players or targets in sequence.
        // Reset ownership once, then let active providers claim the parts they actually deform.
        for (var part : new net.minecraft.client.model.ModelPart[]{model.head,model.hat,model.body,model.jacket,
                model.leftArm,model.rightArm,model.leftSleeve,model.rightSleeve,model.leftLeg,model.rightLeg,model.leftPants,model.rightPants})
            ((Surface)(Object)part).sscExtras$reshaped(false);
        SHAPES.values().forEach(shape -> shape.apply(model, player));
    }
    public static void render(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack matrices,
                              VertexConsumerProvider buffers, int light, float delta, Identifier skinTexture) {
        SHAPES.values().forEach(shape -> shape.render(model, player, matrices, buffers, light, delta, skinTexture));
    }
    public static void renderSurface(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack matrices,
                                     net.minecraft.client.render.VertexConsumer vertices, int light, int overlay,
                                     float red, float green, float blue, float alpha) {
        SHAPES.values().forEach(shape -> shape.renderSurface(model, player, matrices, vertices, light, overlay, red, green, blue, alpha));
    }
}
