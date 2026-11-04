package sscextras.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import squeek.appleskin.api.food.FoodValues;
import sscextras.client.DietTooltipLayout;

@Pseudo
@Mixin(targets = "squeek.appleskin.client.TooltipOverlayHandler", remap = false)
public abstract class DietAppleSkinFabricTooltipMixin {
    // Forge has this outer class but renders in FoodTooltipRenderer instead.
    @ModifyArgs(method = "onRenderTooltip", require = 0, remap = false, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawTexture(Lnet/minecraft/util/Identifier;IIIFFIIII)V", remap = true))
    private void sscExtras$leftFilled(Args args, @Local(name = "i") int index,
                                    @Local(ordinal = 0) FoodValues base, @Local(ordinal = 1) FoodValues modified) {
        args.set(1, DietTooltipLayout.iconX(args.get(1), index, args.get(6), base, modified));
    }
}
