package sscextras.mixin;

import net.onixary.shapeShifterCurseFabric.render.form_render.FormRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

/** SSC also renders hands directly, after Gecko clears its ordinary render context. */
@Mixin(value = GeoObjectRenderer.class, remap = false)
public abstract class FormRendererLifecycleMixin {
    @Inject(method = "getAnimatable", at = @At("RETURN"), cancellable = true)
    private void sscExtras$nativeFormContext(CallbackInfoReturnable<GeoAnimatable> ci) {
        if (ci.getReturnValue() == null && (Object)this instanceof FormRenderer form)
            ci.setReturnValue(form.realAnimatable);
    }
}
