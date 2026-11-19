package sscextras.entities.player.bodymorph;

import net.onixary.shapeShifterCurseFabric.player_form.NormalForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.entities.player.SscForms;

/** The mature molded player rig uses SSC's normal render path and the shared anatomy deformations. */
public final class MoldedDrakeForm extends NormalForm {
    public MoldedDrakeForm(boolean permanent) {
        super(BodyParts.id(permanent ? "molded_drake_3" : "drake_morph"));
        if (permanent) {
            SscForms.configureStage(this, 3);
            appendFlag(FormUtils.CatalystImmune, FormUtils.NoCursedMoonTFTarget);
        } else {
            // Keep the Original Shifter's susceptibility; only anatomy can complete this course.
            formFlag(FormUtils.CanHaveTransformEffect, FormUtils.TransformEffectCanApply,
                    FormUtils.NoInstinct, FormUtils.InhibitorImmune, FormUtils.NoCursedMoonTFTarget);
        }
        applyScaleFunc(RESET_SCALE_FUNC);
    }
}
