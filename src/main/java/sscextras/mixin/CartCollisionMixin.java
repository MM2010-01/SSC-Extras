package sscextras.mixin;

import com.google.common.collect.Iterables;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.Entity;
import net.minecraft.util.shape.VoxelShape;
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

    @ModifyExpressionValue(
            method = "adjustMovementForCollisions(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/util/math/Box;Lnet/minecraft/world/World;Ljava/util/List;)Lnet/minecraft/util/math/Vec3d;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBlockCollisions(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/Box;)Ljava/lang/Iterable;"))
    private static Iterable<VoxelShape> sscExtras$cartObstacles(Iterable<VoxelShape> blocks, Entity mover) {
        if (mover instanceof CartEntity cart) return Iterables.filter(blocks, cart::blocksMovement);
        return blocks;
    }
}
