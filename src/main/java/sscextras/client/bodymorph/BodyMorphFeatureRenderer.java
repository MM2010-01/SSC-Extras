package sscextras.client.bodymorph;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import sscextras.items.morph.Stretchers;

public final class BodyMorphFeatureRenderer extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {
    private final StretcherEquipmentModel equipment = new StretcherEquipmentModel();
    public BodyMorphFeatureRenderer(PlayerEntityRenderer renderer) { super(renderer); }
    @Override public void render(MatrixStack matrices, VertexConsumerProvider buffers, int light, AbstractClientPlayerEntity player,
                                 float limbAngle, float limbDistance, float delta, float age, float yaw, float pitch) {
        if (player.isInvisible() || player.isSpectator()) return;
        var model = getContextModel();
        // Use the owning renderer's displayed skin, including SSC's base/custom-skin choice.
        BodyMorphModels.render(model, player, matrices, buffers, light, delta, getTexture(player));
        if (!Stretchers.originalBody(player)) return;
        if (model.head.visible && Stretchers.SNOUT.equipped(player).stream().anyMatch(worn -> Stretchers.SNOUT.visible(player, worn)))
            equipment.snout(model, player, matrices, buffers, light);
        if (model.body.visible && Stretchers.SPINE.equipped(player).stream().anyMatch(worn -> Stretchers.SPINE.visible(player, worn)))
            equipment.spine(model, player, matrices, buffers, light);
    }
}
