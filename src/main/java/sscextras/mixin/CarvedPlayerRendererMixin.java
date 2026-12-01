package sscextras.mixin;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.client.CarvedRendering;
import sscextras.entities.guardian.CarvedBody;

@Mixin(PlayerEntityRenderer.class)
public abstract class CarvedPlayerRendererMixin {
    @Inject(method="render(Lnet/minecraft/client/network/AbstractClientPlayerEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",at=@At("HEAD"),cancellable=true)
    private void carvedRig(AbstractClientPlayerEntity player, float yaw, float delta, MatrixStack matrices,
            VertexConsumerProvider buffers, int light, CallbackInfo ci) {
        if (CarvedRendering.render(player,yaw,delta,matrices,buffers,light)) ci.cancel();
    }
    @Inject(method={"renderLeftArm","renderRightArm"},at=@At("HEAD"),cancellable=true)
    private void carvedForelimb(MatrixStack matrices,VertexConsumerProvider buffers,int light,AbstractClientPlayerEntity player,CallbackInfo ci) {
        var body=CarvedBody.of(player);
        if (body!=null && body.appearance.contains("Species")) ci.cancel();
    }
}
