package sscextras.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.client.RestrictedVision;

@Mixin(GameRenderer.class)
public abstract class RestrictedVisionOverlayMixin {
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/DiffuseLighting;enableGuiDepthLighting()V", shift = At.Shift.AFTER))
    private void sscExtras$blinkers(float tickDelta, long startTime, boolean tick, CallbackInfo ci) {
        var client = MinecraftClient.getInstance();
        if (!tick || client.world == null || !RestrictedVision.overlayRequired() && !sscextras.client.HypnoGogglesVision.active()) return;
        var context = new DrawContext(client, client.getBufferBuilders().getEntityVertexConsumers());
        sscextras.client.HypnoGogglesVision.render(context, tickDelta);
        RestrictedVision.renderOverlay(context);
        context.draw();
    }
}
