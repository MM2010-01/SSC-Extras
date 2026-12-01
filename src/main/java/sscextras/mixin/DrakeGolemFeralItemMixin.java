package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.MinecraftClient;
import net.onixary.shapeShifterCurseFabric.features.ExtraItemFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.entities.golem.DrakeGolem;

@Mixin(value = ExtraItemFeatureRenderer.class, remap = false)
public abstract class DrakeGolemFeralItemMixin {
    // The local golem already renders its item from the authored bite in the first-person pass.
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
            target = "Ldev/tr7zw/firstperson/FirstPersonModelCore;isEnabled()Z"))
    private boolean sscExtras$useGenericFeralItem(boolean enabled) {
        var player = MinecraftClient.getInstance().player;
        return enabled && (player == null || !DrakeGolem.is(player));
    }
}
