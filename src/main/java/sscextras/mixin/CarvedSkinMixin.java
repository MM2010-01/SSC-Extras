package sscextras.mixin;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.client.CarvedRendering;

@Mixin(AbstractClientPlayerEntity.class)
public abstract class CarvedSkinMixin {
    @Inject(method="getSkinTexture",at=@At("HEAD"),cancellable=true)
    private void carvedSkin(CallbackInfoReturnable<Identifier> cir) {
        var skin = CarvedRendering.skin((AbstractClientPlayerEntity)(Object)this);
        if (skin != null) cir.setReturnValue(skin.getSkinTexture());
    }
    @Inject(method="getModel",at=@At("HEAD"),cancellable=true)
    private void carvedBuild(CallbackInfoReturnable<String> cir) {
        var skin = CarvedRendering.skin((AbstractClientPlayerEntity)(Object)this);
        if (skin != null) cir.setReturnValue(skin.getModel());
    }
}
