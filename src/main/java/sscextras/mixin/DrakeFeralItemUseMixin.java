package sscextras.mixin;

import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.items.guardian.GuardianEquipment;

@Mixin(ItemStack.class)
public abstract class DrakeFeralItemUseMixin {
    @Inject(method = "useOnBlock", at = @At("HEAD"), cancellable = true)
    private void sscExtras$blockItemsOnly(ItemUsageContext context, CallbackInfoReturnable<ActionResult> cir) {
        var player = context.getPlayer();
        if (player != null && (GuardianEquipment.blocksDeployment(player, (ItemStack)(Object)this)
                || !DrakeFeralization.canUse(player, (ItemStack)(Object)this)
                || !sscextras.entities.player.PlayerMind.allow(player, sscextras.entities.player.MentalContext.item(
                    ((ItemStack)(Object)this).getItem() instanceof net.minecraft.item.BlockItem ? sscextras.entities.player.MentalContext.Action.PLACE : sscextras.entities.player.MentalContext.Action.USE,
                    (ItemStack)(Object)this))
                || sscextras.entities.drakes.FormItemRestrictions.prevents(player, (ItemStack)(Object)this))) cir.setReturnValue(ActionResult.FAIL);
    }

    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void sscExtras$cuffedDeployment(World world, PlayerEntity player, Hand hand, CallbackInfoReturnable<TypedActionResult<ItemStack>> cir) {
        var stack = (ItemStack)(Object)this;
        if (GuardianEquipment.blocksDeployment(player, stack)) cir.setReturnValue(TypedActionResult.fail(stack));
    }
}
