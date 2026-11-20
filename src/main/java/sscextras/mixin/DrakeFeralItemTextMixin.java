package sscextras.mixin;

import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.client.FeralPerception;
import sscextras.client.MentalPerception;
import sscextras.entities.drakes.FeralText;
import java.util.List;
import java.util.Optional;

@Mixin(value = ItemStack.class, priority = 500)
public abstract class DrakeFeralItemTextMixin {
    @Inject(method = "getName", at = @At("RETURN"), cancellable = true)
    private void sscExtras$unknownItem(CallbackInfoReturnable<Text> cir) {
        var known = MentalPerception.knownItemName((ItemStack)(Object)this);
        if (known != null) cir.setReturnValue(known);
        else if (FeralPerception.active()) cir.setReturnValue(FeralText.itemName((ItemStack)(Object)this, cir.getReturnValue()));
        else if (MentalPerception.unreadable((ItemStack)(Object)this)) cir.setReturnValue(MentalPerception.scramble(cir.getReturnValue()));
    }
    @Inject(method = "getTooltip", at = @At("RETURN"), cancellable = true)
    private void sscExtras$noItemDetails(CallbackInfoReturnable<List<Text>> cir) {
        var stack = (ItemStack)(Object)this;
        var reading = MentalPerception.itemReading(stack);
        if (reading != null) cir.setReturnValue(reading.tooltip(stack));
        else if (FeralPerception.active()) cir.setReturnValue(new java.util.ArrayList<>(List.of(stack.getName())));
        else if (MentalPerception.unreadable(stack))
            cir.setReturnValue(new java.util.ArrayList<>(cir.getReturnValue().stream().map(MentalPerception::scramble).toList()));
    }
    @Inject(method = "getTooltipData", at = @At("RETURN"), cancellable = true)
    private void sscExtras$noBundlePreview(CallbackInfoReturnable<Optional<net.minecraft.client.item.TooltipData>> cir) {
        if (FeralPerception.active() || MentalPerception.unreadable((ItemStack)(Object)this)) cir.setReturnValue(Optional.empty());
    }
}
