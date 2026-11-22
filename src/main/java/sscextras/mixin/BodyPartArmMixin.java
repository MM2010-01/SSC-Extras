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
import sscextras.client.KoboldSurfaces;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerEntityRenderer.class)
public abstract class BodyPartArmMixin {
    @ModifyExpressionValue(method={"getTexture(Lnet/minecraft/client/network/AbstractClientPlayerEntity;)Lnet/minecraft/util/Identifier;", "renderArm"},
            at=@At(value="INVOKE",target="Lnet/minecraft/client/network/AbstractClientPlayerEntity;getSkinTexture()Lnet/minecraft/util/Identifier;"))
    private Identifier originalSurface(Identifier skin, @Local(argsOnly=true) AbstractClientPlayerEntity player) {
        return KoboldSurfaces.originalSkin(player,skin);
    }
    @WrapMethod(method="renderArm")
    private void partMaterial(MatrixStack matrices, VertexConsumerProvider buffers, int light,
            AbstractClientPlayerEntity player, ModelPart arm, ModelPart sleeve, Operation<Void> original) {
        var before=BodyPartMaterials.enter(player,buffers,net.minecraft.client.render.RenderLayer.getEntitySolid(KoboldSurfaces.originalSkin(player,player.getSkinTexture())));
        try {
            original.call(matrices,buffers,light,player,arm,sleeve);
            var model=((PlayerEntityRenderer)(Object)this).getModel();
            if (!(model instanceof sscextras.client.AuthoredPlayerModel))
                sscextras.client.bodymorph.ClawDeformation.renderArm(arm,player,arm==model.leftArm,matrices,buffers,light);
        }
        finally { BodyPartMaterials.restore(before); }
    }
}
