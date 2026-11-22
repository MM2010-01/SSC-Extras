package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.bodymorph.MoldedDrake;

/** Commands and the native form scroll share this boundary; loads and anatomy reconciliation do not. */
@Mixin(value = TransformManager.class, remap = false)
public abstract class MoldedDrakeSelectionMixin {
    @Inject(method = "setForm", at = @At("TAIL"))
    private static void selectedAnatomy(PlayerEntity player, CallbackInfo ci) {
        selected(player, FormUtils.getPlayerForm(player));
    }

    @Inject(method = "forceTransform", at = @At("HEAD"))
    private static void reselectedAnatomy(PlayerEntity player, IForm form, boolean immediately,
                                         CallbackInfoReturnable<Boolean> cir) {
        // SSC short-circuits same-form requests, including an Original with partial saved morphs.
        if (form.isPlayerForm(player)) selected(player, form);
    }

    @org.spongepowered.asm.mixin.Unique
    private static void selected(PlayerEntity player, IForm form) {
        MoldedDrake.applySelection(player, form);
        sscextras.entities.kobold.KoboldMorph.selected(player, form);
    }
}
