package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.ITransformReason;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.entities.guardian.RuneboundGuardian;

/** Redirect only the creature-selected first instinct transformation; native reason selection handles the rest. */
@Mixin(value = InstinctUtils.class, remap = false)
public abstract class TransformManagerMixin {
    @Redirect(method = "checkThreshold", at = @At(value = "INVOKE", target =
            "Lnet/onixary/shapeShifterCurseFabric/player_form/IForm;_getNextForm"))
    private static IForm sscExtras$chooseCreature(IForm current, PlayerEntity player, ITransformReason reason) {
        IForm target = CreatureInstinct.getTarget(player);
        if (CreatureInstinct.originalBody(current)) {
            if (target == null && player.hasStatusEffect(RuneboundGuardian.CURSE)) target = RuneboundGuardian.CURSE.getToForm(player);
            if (target != null && FormUtils.isFormCanUse(player, target)) return target;
        }
        return current._getNextForm(player, reason);
    }
}
