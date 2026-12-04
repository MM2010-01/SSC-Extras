package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.guardian.GuardianCores;
import sscextras.items.golem.GolemCoreItem;

@Mixin(ItemStack.class)
public abstract class GuardianCoreItemMixin {
    /** Old saves stored empty cores as occupied items with a flag. This also runs when a box unpacks. */
    @ModifyReturnValue(method = "fromNbt", at = @At("RETURN"))
    private static ItemStack sscExtras$restoreEmptyCore(ItemStack stack) {
        return stack.getItem() instanceof GolemCoreItem && stack.hasNbt() && stack.getNbt().getBoolean("Abandoned")
                ? GuardianCores.INACTIVE_CORE.getDefaultStack() : stack;
    }

    @Inject(method = "inventoryTick", at = @At("TAIL"))
    private void sscExtras$followCarriedCore(World world, Entity holder, int slot, boolean selected, CallbackInfo ci) {
        if (!world.isClient && ((ItemStack)(Object)this).hasNbt()) {
            sscextras.items.inventory.TrackedItemLocations.observe((ItemStack)(Object)this, holder);
        }
    }
}
