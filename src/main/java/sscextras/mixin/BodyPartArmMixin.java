package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import sscextras.client.bodymorph.BodyPartMaterials;

@Mixin(PlayerEntityRenderer.class)
public abstract class BodyPartArmMixin {
    @WrapMethod(method="renderArm")
    private void partMaterial(MatrixStack matrices, VertexConsumerProvider buffers, int light,
            AbstractClientPlayerEntity player, ModelPart arm, ModelPart sleeve, Operation<Void> original) {
        var before=BodyPartMaterials.enter(player,buffers,net.minecraft.client.render.RenderLayer.getEntitySolid(player.getSkinTexture()));
        try {
            original.call(matrices,buffers,light,player,arm,sleeve);
            var model=((PlayerEntityRenderer)(Object)this).getModel();
            if (!(model instanceof sscextras.client.AuthoredPlayerModel))
                sscextras.client.bodymorph.ClawDeformation.renderArm(arm,player,arm==model.leftArm,matrices,buffers,light);
        }
        finally { BodyPartMaterials.restore(before); }
    }
}
