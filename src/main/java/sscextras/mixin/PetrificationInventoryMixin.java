package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import sscextras.entities.petrification.Petrification;

@Mixin(PlayerInventory.class)
public abstract class PetrificationInventoryMixin {
    @Shadow @Final public PlayerEntity player;
    @Inject(method = {"scrollInHotbar", "swapSlotWithHotbar", "addPickBlock"}, at = @At("HEAD"), cancellable = true)
    private void petrificationKeepHotbar(CallbackInfo ci) {
        if (Petrification.frozen(player)) ci.cancel();
    }
    @Inject(method = "dropSelectedItem", at = @At("HEAD"), cancellable = true)
    private void petrificationKeepItem(boolean entireStack, CallbackInfoReturnable<ItemStack> cir) {
        if (Petrification.frozen(player)) cir.setReturnValue(ItemStack.EMPTY);
    }
}
