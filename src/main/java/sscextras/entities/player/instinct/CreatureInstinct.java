package sscextras.entities.player.instinct;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import sscextras.entities.player.SscForms;
import sscextras.entities.player.SscTransforms;
import net.onixary.shapeShifterCurseFabric.status_effects.BaseTransformativeStatusEffect;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.SscExtras;
import sscextras.config.SscExtrasGameRules;

public final class CreatureInstinct {
    public static final float PERMANENT_INSTINCT_COST = 10.0f;
    private static final float GUARDIAN_INSTINCT_COST = 5.0f;

    private CreatureInstinct() { }

    /** A partial Drake Morph keeps the Original Shifter's creature-curse buildup. */
    public static boolean originalBody(IForm form) {
        return form == RegPlayerForms.ORIGINAL_SHIFTER || form == sscextras.entities.player.bodymorph.MoldedDrake.MORPH;
    }

    public static boolean add(PlayerEntity player, BaseTransformativeStatusEffect effect) {
        return add(player, effect, SscExtras.instinctPerHit());
    }

    public static boolean add(PlayerEntity player, BaseTransformativeStatusEffect effect, float amount) {
        if (!canGain(player, effect)) return false;
        IForm current = FormUtils.getPlayerForm(player);
        IForm target = effect.getToForm(player);
        boolean original = originalBody(current);

        PlayerFormComponent instinct = PlayerFormComponent.COMPONENT.get(player);
        InstinctTarget state = (InstinctTarget) instinct;
        if (original) {
            Identifier previous = state.sscExtras$getTarget();
            // A new species starts its own buildup instead of inheriting another creature's progress.
            if (previous != null && !previous.equals(target.getFormID())) {
                instinct.instinctValue = 0;
            }
            state.sscExtras$setTarget(target.getFormID());
        }
        sscextras.items.collar.Collars.equipCarried(player);
        instinct.instinctValue = applyGain(player, instinct.instinctValue,
                sscextras.items.collar.Collars.gain(player, amount) / costMultiplier(player));
        PlayerFormComponent.COMPONENT.sync(player);
        return true;
    }

    /** Shared final gain boundary: native suppression/clamping, then INT loss for accepted instinct only. */
    public static float applyGain(PlayerEntity player, float current, float gain) {
        if (gain > 0 && sscextras.entities.player.bodymorph.MoldedDrake.complete(player)) return current;
        float next = sscextras.items.cuffs.MetalCuffs.apply(player, current, gain);
        sscextras.entities.player.MentalProgression.instinctGained(player, Math.max(0, next - current));
        return next;
    }

    public static boolean canGain(PlayerEntity player, BaseTransformativeStatusEffect effect) {
        if (!(player instanceof ServerPlayerEntity) || !player.isAlive()
                || player.isCreative() || player.isSpectator() || effect == null
                || sscextras.entities.player.bodymorph.MoldedDrake.complete(player)
                || SscTransforms.transforming(player)
                || InstinctUtils.playerInstinctLock.getOrDefault(player.getUuid(), false)) {
            return false;
        }
        return matchesForm(player, effect);
    }

    public static boolean matchesForm(PlayerEntity player, BaseTransformativeStatusEffect effect) {
        if (effect == null) return false;
        IForm current = FormUtils.getPlayerForm(player);
        IForm target = effect.getToForm(player);
        if (target == null || SscForms.stage(target) < 0 || target.getFormGroup() == null) {
            return false;
        }
        boolean original = originalBody(current);
        if (!original && (SscForms.stage(current) < 0
                || (SscForms.stage(current) >= 2 && permanentTarget(player) == null)
                || current.getFormGroup() == null
                || !current.getFormGroup().getGroupID().equals(target.getFormGroup().getGroupID()))) {
            return false;
        }

        return true;
    }

    public static float cooldownRate(PlayerEntity player, PlayerFormComponent instinct) {
        if (instinct.instinctValue >= 100 || !player.isAlive() || player.isCreative() || player.isSpectator()
                || SscTransforms.transforming(player)
                || InstinctUtils.playerInstinctLock.getOrDefault(player.getUuid(), false)) return 0;
        IForm form = FormUtils.getPlayerForm(player);
        float rate = originalBody(form) ? -0.025f
                : permanentTarget(player) != null ? -0.005f : 0;
        return rate / progressionCostMultiplier(player);
    }

    public static void clearTarget(PlayerEntity player) {
        ((InstinctTarget) PlayerFormComponent.COMPONENT.get(player)).sscExtras$setTarget(null);
    }

    public static IForm permanentTarget(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player);
        if (form.getFormGroup() == sscextras.entities.guardian.RuneboundGuardian.GROUP) return null;
        if (SscForms.stage(form) != 2 || form.getFormGroup() == null
                || !(form.getFormID().getNamespace().equals("ssc-extras")
                || SscExtrasGameRules.permanentProgressionUnlocked(player, form.getFormID()))) return null;
        return SscForms.firstAtStage(form.getFormGroup(), 3, player);
    }

    public static float costMultiplier(PlayerEntity player) {
        return (permanentTarget(player) != null ? PERMANENT_INSTINCT_COST : 1.0f) * progressionCostMultiplier(player);
    }

    public static float progressionCostMultiplier(PlayerEntity player) {
        int stage = RuneboundGuardian.stage(player);
        if (stage >= 0) return stage < 3 ? GUARDIAN_INSTINCT_COST : 1;
        if (originalBody(FormUtils.getPlayerForm(player))) {
            var target = getTarget(player);
            if (target != null) {
                if (target.getFormGroup() == RuneboundGuardian.GROUP) return GUARDIAN_INSTINCT_COST;
            } else {
                var curse = EffectManager.getTransformativeEffect(player);
                if (curse != null && curse.getTransformativeEffectType() == RuneboundGuardian.CURSE)
                    return GUARDIAN_INSTINCT_COST;
            }
        }
        return sscextras.entities.drakes.DrakeInstinct.costMultiplier(player);
    }

    public static IForm getTarget(PlayerEntity player) {
        Identifier id = ((InstinctTarget) PlayerFormComponent.COMPONENT.get(player)).sscExtras$getTarget();
        return id == null ? null : RegPlayerForms.playerForms.get(id);
    }

    /** Current form, or the pending creature/curse form while still an Original Shifter. */
    public static IForm progressionForm(PlayerEntity player) {
        IForm current = FormUtils.getPlayerForm(player);
        if (!originalBody(current)) return current;
        IForm target = getTarget(player);
        if (target != null) return target;
        var curse = EffectManager.getTransformativeEffect(player);
        target = curse == null ? null : curse.getTransformativeEffectType().getToForm(player);
        return target == null ? current : target;
    }
}
