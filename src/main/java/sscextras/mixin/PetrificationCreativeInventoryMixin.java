package sscextras.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.petrification.Petrification;

@Mixin(CreativeInventoryScreen.class)
public abstract class PetrificationCreativeInventoryMixin {
    // Creative slots mutate the local inventory before reaching the interaction manager.
    @Inject(method = "onMouseClick", at = @At("HEAD"), cancellable = true)
    private void petrificationNoCreativeEdits(CallbackInfo ci) {
        var player = MinecraftClient.getInstance().player;
        if (player != null && Petrification.frozen(player)) ci.cancel();
    }
}
