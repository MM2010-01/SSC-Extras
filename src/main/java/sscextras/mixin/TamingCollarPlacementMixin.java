package sscextras.mixin;

import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.items.collar.TamingCollar;

@Mixin(BlockItem.class)
public abstract class TamingCollarPlacementMixin {
    @Inject(method = "place(Lnet/minecraft/item/ItemPlacementContext;)Lnet/minecraft/util/ActionResult;", at = @At("HEAD"), cancellable = true)
    private void sscExtras$preventPlacement(ItemPlacementContext context, CallbackInfoReturnable<ActionResult> cir) {
        if (context.getPlayer() != null && (TamingCollar.restricted(context.getPlayer())
                || sscextras.items.drakes.DrakeShoes.restricted(context.getPlayer())
                || sscextras.events.drakes.DrakeSoulbinding.restrained(context.getPlayer())
                || sscextras.items.guardian.GuardianEquipment.blocksPlacement(context.getPlayer(), context.getStack())))
            cir.setReturnValue(ActionResult.FAIL);
    }

    @Inject(method = "place(Lnet/minecraft/item/ItemPlacementContext;)Lnet/minecraft/util/ActionResult;", at = @At("RETURN"))
    private void sscExtras$witnessForeignBlock(ItemPlacementContext context, CallbackInfoReturnable<ActionResult> cir) {
        if (context.getPlayer() != null && cir.getReturnValue().isAccepted())
            sscextras.structures.drakes.DrakeStableMaintenance.caughtPlacing(context.getPlayer(), context.getBlockPos());
    }
}
