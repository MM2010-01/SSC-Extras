package sscextras.mixin;

import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import sscextras.entities.cart.*;

/** Lifecycle is driven by the cart and the native entity-unload event. */
@Mixin(LivingEntity.class)
public abstract class CartHaulerMixin implements CartTowing.State {
    @Unique private CartEntity sscExtras$cart;
    @Override public CartEntity sscExtras$towedCart() { return sscExtras$cart; }
    @Override public void sscExtras$towedCart(CartEntity cart) { sscExtras$cart=cart; }
}
