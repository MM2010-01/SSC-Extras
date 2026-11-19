package sscextras.mixin;

import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.SmithingRecipe;
import net.minecraft.screen.SmithingScreenHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.items.collar.EquipmentCleansingRecipe;

/** SSC's broad Morphscale base predicate must not divert a cleansing reagent. */
@Mixin(SmithingScreenHandler.class)
public abstract class CleansingSmithingMixin {
    @Shadow @Final private List<SmithingRecipe> recipes;

    @Inject(method = "getSlotFor", at = @At("HEAD"), cancellable = true)
    private void routeCleansingKey(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        if (((SmithingScreenHandler)(Object)this).getSlot(SmithingScreenHandler.TEMPLATE_ID).getStack().isEmpty()
                && recipes.stream().anyMatch(recipe ->
                recipe instanceof EquipmentCleansingRecipe && recipe.testAddition(stack)))
            cir.setReturnValue(SmithingScreenHandler.MATERIAL_ID);
    }
}
