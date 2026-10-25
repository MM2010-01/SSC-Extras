package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.client.bodymorph.BodyMorphModels;

/** Native skin pass also runs for spectator heads, where equipment features are deliberately skipped. */
@Mixin(LivingEntityRenderer.class)
public abstract class BodyMorphSurfaceMixin {
    @WrapOperation(method = "render(Lnet/minecraft/entity/LivingEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/VertexConsumerProvider;getBuffer(Lnet/minecraft/client/render/RenderLayer;)Lnet/minecraft/client/render/VertexConsumer;"))
    private VertexConsumer selectedBodyLayer(net.minecraft.client.render.VertexConsumerProvider buffers,net.minecraft.client.render.RenderLayer layer,
            Operation<VertexConsumer> original,@Share("bodyLayer") LocalRef<net.minecraft.client.render.RenderLayer> selected) {
        selected.set(layer);return original.call(buffers,layer);
    }
    @WrapOperation(method = "render(Lnet/minecraft/entity/LivingEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/model/EntityModel;render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumer;IIFFFF)V"))
    private void bodyMorphSurface(EntityModel<?> model, MatrixStack matrices, VertexConsumer vertices,
                                  int light, int overlay, float red, float green, float blue, float alpha,
                                  Operation<Void> original, @Local(argsOnly = true) LivingEntity entity,
                                  @Local(argsOnly = true) net.minecraft.client.render.VertexConsumerProvider buffers,
                                  @Share("bodyLayer") LocalRef<net.minecraft.client.render.RenderLayer> layer) {
        var before = entity instanceof net.minecraft.entity.player.PlayerEntity player
                ? sscextras.client.bodymorph.BodyPartMaterials.enter(player,buffers,layer.get()) : sscextras.client.bodymorph.BodyPartMaterials.context();
        try { original.call(model, matrices, vertices, light, overlay, red, green, blue, alpha); }
        finally { sscextras.client.bodymorph.BodyPartMaterials.restore(before); }
        if (entity instanceof AbstractClientPlayerEntity player && model instanceof PlayerEntityModel<?> playerModel)
            BodyMorphModels.renderSurface(playerModel, player, matrices, vertices, light, overlay, red, green, blue, alpha);
    }
}
