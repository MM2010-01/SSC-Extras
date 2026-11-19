package sscextras.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.cart.CartTowing;

/** Uses vanilla's synchronized input edge; no input polling or custom packet. */
@Mixin(Entity.class)
public abstract class CartSneakMixin {
    @Inject(method="setSneaking",at=@At("HEAD"))
    private void sscExtras$cartSneak(boolean sneaking,CallbackInfo ci) {
        if(sneaking && (Object)this instanceof ServerPlayerEntity player && !player.isSneaking())CartTowing.sneak(player);
    }
}
