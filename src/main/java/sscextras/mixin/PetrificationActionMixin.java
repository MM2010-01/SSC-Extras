package sscextras.mixin;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import sscextras.entities.petrification.Petrification;

@Mixin(MinecraftClient.class)
public abstract class PetrificationActionMixin {
    @Inject(method = "handleInputEvents", at = @At("HEAD"))
    private void petrificationHotbarKeys(CallbackInfo ci) {
        var client = (MinecraftClient)(Object)this;
        if (client.player == null || !Petrification.frozen(client.player)) return;
        for (var key : client.options.hotbarKeys) while (key.wasPressed()) { }
        while (client.options.swapHandsKey.wasPressed()) { }
        while (client.options.dropKey.wasPressed()) { }
    }
    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void petrificationNoAttack(CallbackInfoReturnable<Boolean> cir) {
        var client = (MinecraftClient)(Object)this;
        if (client.player != null && Petrification.frozen(client.player)) cir.setReturnValue(false);
    }
    @Inject(method = {"handleBlockBreaking", "doItemUse", "doItemPick"}, at = @At("HEAD"), cancellable = true)
    private void petrificationNoUse(CallbackInfo ci) {
        var client = (MinecraftClient)(Object)this;
        if (client.player == null || !Petrification.frozen(client.player)) return;
        if (client.interactionManager != null) client.interactionManager.cancelBlockBreaking();
        ci.cancel();
    }
}
