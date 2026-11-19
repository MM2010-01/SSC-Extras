package sscextras.mixin;

import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.cart.CartEntity;

/** Native collision queries ask the moving entity, so the hitch exemption must work both ways. */
@Mixin(Entity.class)
public abstract class CartCollisionMixin {
    @Inject(method="collidesWith", at=@At("HEAD"), cancellable=true)
    private void sscExtras$ownCart(Entity other, CallbackInfoReturnable<Boolean> result) {
        if (other instanceof CartEntity cart && cart.hauler() == (Object)this) result.setReturnValue(false);
    }
}
