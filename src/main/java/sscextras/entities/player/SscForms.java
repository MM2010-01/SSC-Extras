package sscextras.entities.player;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.IFormGroup;
import net.onixary.shapeShifterCurseFabric.player_form.ISubForm;
import net.onixary.shapeShifterCurseFabric.player_form.NormalForm;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;

/** Native form queries at the boundary of Extras' existing zero-based stage contracts. */
public final class SscForms {
    private SscForms() { }
    /** The two native Original identities, before and after the curse is enabled. */
    public static boolean isOriginal(IForm form) {
        return form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE || form == RegPlayerForms.ORIGINAL_SHIFTER;
    }

    /** Select an anatomy-driven identity while retaining SSC's transition hooks and form history. */
    public static void selectAnatomy(PlayerEntity player, IForm form) {
        FormUtils._setForm(player, form);
        FormUtils.updateFormHistory(player, form);
    }

    public static int stage(IForm form) {
        if (form == null || form.getFormTier() <= 0) return -1;
        return FormUtils.SpecialForm.hasFlag(form) ? 5 : form.getFormTier() - 1;
    }

    public static IForm master(IForm form) {
        return form instanceof ISubForm subForm ? subForm.getMasterForm() : form;
    }

    public static boolean hasStage(IFormGroup group, int stage) {
        var forms = group == null ? null : group.getFormWeightList(stage + 1);
        return forms != null && forms.stream().anyMatch(pair -> pair.getLeft() != null && pair.getLeft() > 0);
    }

    public static IForm atStage(IFormGroup group, int stage, PlayerEntity player) {
        return group == null ? null : group.getRandomForm(stage + 1, player.getRandom(),
                form -> FormUtils.isFormCanUse(player, form));
    }

    /** Eligibility and display queries must not consume the player's random sequence. */
    public static IForm firstAtStage(IFormGroup group, int stage, PlayerEntity player) {
        var forms = group == null ? null : group.getFormWeightList(stage + 1);
        if (forms != null) for (var entry : forms) {
            if (entry.getLeft() != null && entry.getLeft() > 0 && FormUtils.isFormCanUse(player, entry.getRight()))
                return entry.getRight();
        }
        return null;
    }

    /** Match SSC's standard stage flags; the form's body power remains its scale owner. */
    public static void configureStage(NormalForm form, int stage) {
        switch (stage) {
            case 0 -> form.formFlag(FormUtils.StarterForm, FormUtils.InitialForm);
            case 1 -> { }
            case 2 -> form.formFlag(FormUtils.InhibitorResist, FormUtils.LockInstinct,
                    FormUtils.CursedMoonFinalForm, FormUtils.CatalystResist, FormUtils.CanTFToFinalForm);
            case 3 -> form.formFlag(FormUtils.FinalForm, FormUtils.InhibitorImmune,
                    FormUtils.NoInstinct, FormUtils.NoCursedMoonEffect);
            default -> throw new IllegalArgumentException("Unsupported Extras stage: " + stage);
        }
    }
}
