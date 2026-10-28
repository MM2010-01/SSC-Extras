package sscextras.mixin;

import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.render.form_render.FormRenderer;
import net.onixary.shapeShifterCurseFabric.render.form_render.FormRenderUtils;
import net.onixary.shapeShifterCurseFabric.util.FormTextureUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.client.FormPlayerModels;

/** Authored player rigs need no missing Geo model lookup during each rendered pass. */
@Mixin(value = FormRenderUtils.class, remap = false)
public abstract class AuthoredFormRendererMixin {
    @Inject(method = "getPlayerAllFormRenderer", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$authoredRig(PlayerEntity player, CallbackInfoReturnable<List<FormRenderer>> ci) {
        if (!FormPlayerModels.owns(player)
                || FormTextureUtils.useTempFormModel && player == MinecraftClient.getInstance().player) return;
        var form = FormUtils.getPlayerForm(player);
        if (form.getRenderLayerOverride() != null) return;
        var layer = form.getFormLayer();
        if (FormRenderUtils.getFormRenderer(layer.getLeft(), layer.getRight()) == null) ci.setReturnValue(List.of());
    }
}
