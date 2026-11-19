package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.onixary.shapeShifterCurseFabric.data.CodexData;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.entities.player.bodymorph.MoldedDrake;
import sscextras.entities.drakes.EarthenDrake;

@Mixin(value = CodexData.class, remap = false)
public abstract class CodexInstinctMixin {
    @Inject(method = "getPlayerStatusText", at = @At("RETURN"), cancellable = true)
    private static void sscExtras$drakeTransformationStatus(PlayerEntity player, CallbackInfoReturnable<Text> cir) {
        if (EarthenDrake.stage(player) >= 0 || MoldedDrake.active(player)) {
            var formId = FormUtils.getPlayerForm(player).getFormID();
            cir.setReturnValue(cir.getReturnValue().copy().append("\n\n")
                    .append(Text.translatable("codex.form." + formId.getNamespace() + "." + formId.getPath() + ".status")));
        }
    }

    @Inject(method = "getDescText", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$permanentWarning(CodexData.ContentType type, PlayerEntity player,
                                                   CallbackInfoReturnable<Text> cir) {
        if (type == CodexData.ContentType.INSTINCTS
                && CreatureInstinct.permanentTarget(player) != null) {
            cir.setReturnValue(Text.translatable("codex.ssc-extras.instincts_2"));
        }
    }

    @Inject(method = "getContentText", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$previousStageHints(CodexData.ContentType type, PlayerEntity player,
                                                     CallbackInfoReturnable<Text> cir) {
        var form = FormUtils.getPlayerForm(player);
        if (type == CodexData.ContentType.INSTINCTS && CreatureInstinct.permanentTarget(player) != null
                && form.getFormGroup() != EarthenDrake.GROUP
                && sscextras.entities.player.SscForms.hasStage(form.getFormGroup(), 1)) {
            cir.setReturnValue(sscextras.entities.player.SscForms.firstAtStage(form.getFormGroup(), 1, player).getContentText(type));
        }
    }
}
