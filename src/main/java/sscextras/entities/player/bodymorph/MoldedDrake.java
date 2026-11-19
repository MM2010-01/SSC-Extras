package sscextras.entities.player.bodymorph;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.onixary.shapeShifterCurseFabric.player_form.*;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.entities.player.SscTransforms;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.items.trainer.QuadrupedalTrainer;
import sscextras.items.morph.Stretchers;

/** Anatomy selects the stage; explicit native transformations can also select its anatomy. */
public final class MoldedDrake {
    public static final IForm MORPH = RegPlayerForms.registerPlayerForm(new MoldedDrakeForm(false));
    public static final IForm FORM = RegPlayerForms.registerPlayerForm(new MoldedDrakeForm(true));
    public static final IFormGroup GROUP = RegPlayerForms.registerPlayerFormGroup(
            new NormalGroup(BodyParts.id("molded_drake")).registerForm(2, 1, MORPH).registerForm(4, 1, FORM));
    private static final java.util.List<net.minecraft.util.Identifier> LIMBS = java.util.List.of(
            BodyParts.LEFT_ARM, BodyParts.RIGHT_ARM, BodyParts.LEFT_LEG, BodyParts.RIGHT_LEG);
    private MoldedDrake() { }

    public static boolean complete(PlayerEntity player) {
        return player != null && FORM.isPlayerForm(player);
    }

    public static boolean active(PlayerEntity player) {
        return player != null && (MORPH.isPlayerForm(player) || complete(player));
    }

    /** Completion prerequisite, separate from the persistent native form identity. */
    public static boolean anatomyComplete(PlayerEntity player) {
        return minimumProgress(player) == BodyMorphState.MAX_PROGRESS;
    }

    /** Every required part must be present; unrelated additions and QUAD alone do not count. */
    public static int minimumProgress(PlayerEntity player) {
        if (player == null) return 0;
        var state = BodyMorphState.get(player);
        if (state == null) return 0; // Native form queries can run during player construction.
        int minimum = BodyMorphState.MAX_PROGRESS;
        for (var limb : LIMBS)
            minimum = Math.min(minimum, state.progress(limb, TrainerMorphs.SHAPE));
        minimum = Math.min(minimum, state.progress(BodyParts.FACE, Stretchers.SNOUT_SHAPE));
        minimum = Math.min(minimum, state.progress(BodyParts.NECK, Stretchers.NECK_SHAPE));
        return Math.min(minimum, state.progress(BodyParts.TAIL, Stretchers.TAIL_SHAPE));
    }

    public static void register() {
        BodyMorphs.onChange(MoldedDrake::finish);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> finish(handler.player));
        ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> finish(player));
    }

    /** Native transformation completion only, never a power reload or anatomy-driven stage change. */
    public static void applySelection(PlayerEntity player, IForm form) {
        if (!(player instanceof ServerPlayerEntity serverPlayer)) return;
        if (form == FORM) {
            BodyMorphs.set(player, java.util.Map.of(BodyParts.FACE, Stretchers.SNOUT_SHAPE,
                    BodyParts.NECK, Stretchers.NECK_SHAPE, BodyParts.TAIL, Stretchers.TAIL_SHAPE),
                    BodyMorphState.MAX_PROGRESS);
            QuadrupedalTrainer.setProgress(serverPlayer, QuadrupedalTrainer.HANDS | QuadrupedalTrainer.FEET,
                    BodyMorphState.MAX_PROGRESS, true);
        } else if (form == RegPlayerForms.ORIGINAL_SHIFTER || form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE) {
            // Clear anatomy first so gait synchronization cannot restore the completed stage.
            BodyMorphs.cure(serverPlayer);
            QuadrupedalTrainer.cure(serverPlayer);
        }
    }

    public static void finish(PlayerEntity player) {
        if (!(player instanceof ServerPlayerEntity serverPlayer) || serverPlayer.networkHandler == null) return;
        var form = FormUtils.getPlayerForm(player);
        if (form != RegPlayerForms.ORIGINAL_SHIFTER && form != RegPlayerForms.ORIGINAL_BEFORE_ENABLE && !active(player)) return;
        int minimum = minimumProgress(player);
        IForm next = minimum == BodyMorphState.MAX_PROGRESS ? FORM : minimum > 0 ? MORPH
                : active(player) ? RegPlayerForms.ORIGINAL_SHIFTER : form;
        if (next == form) return;
        if (next == FORM) {
            EffectManager.clearTransformativeEffect(player);
            InstinctUtils.clearInstinct(player);
            if (SscTransforms.transforming(player)) SscTransforms.cancel(serverPlayer);
        }
        // Partial anatomy is still susceptible. Keep its existing curse and pending transition.
        FormUtils._setForm(player, next);
        FormUtils.updateFormHistory(player, next);
    }
}
