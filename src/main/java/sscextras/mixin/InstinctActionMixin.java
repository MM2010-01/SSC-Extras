package sscextras.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.apace100.calio.data.SerializableData;
import net.onixary.shapeShifterCurseFabric.additional_power.AddInstinctAction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** SSC's shipped combat powers still use zero to mean an immediate one-shot gain. */
@Mixin(value = AddInstinctAction.class, remap = false)
public abstract class InstinctActionMixin {
    @ModifyArg(method = "action", at = @At(value = "INVOKE",
            target = "Lnet/onixary/shapeShifterCurseFabric/player_form/utils/InstinctUtils;addInstinctEffect"), index = 3)
    private static int sscExtras$preserveZeroDurationActions(int duration,
            @Local(argsOnly = true) SerializableData.Instance data) {
        // 1.10 multiplies immediate values by duration; zero used to apply the value once.
        var id = data.getId("instinct_effect_id");
        if (duration != 0 || !id.getNamespace().equals("shape-shifter-curse")) return duration;
        return switch (id.getPath()) {
            case "form_axolotl_attack_fish", "form_ocelot_attack_livestock",
                    "form_familiar_fox_absorb_energy", "form_snow_fox_critical_attack" -> 1;
            default -> duration;
        };
    }
}
