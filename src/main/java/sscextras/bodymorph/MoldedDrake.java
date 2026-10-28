package sscextras.bodymorph;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.player.SscTransforms;
import sscextras.trainer.TrainerMorphs;

/** A completed original body, derived from its saved anatomy rather than a second form/state owner. */
public final class MoldedDrake {
    private static final java.util.List<net.minecraft.util.Identifier> LIMBS = java.util.List.of(
            BodyParts.LEFT_ARM, BodyParts.RIGHT_ARM, BodyParts.LEFT_LEG, BodyParts.RIGHT_LEG);
    private MoldedDrake() { }

    public static boolean complete(PlayerEntity player) {
        if (player == null || !Stretchers.originalBody(player)) return false;
        var state = BodyMorphState.get(player);
        if (state == null) return false; // Native form queries can run during player construction.
        for (var limb : LIMBS)
            if (state.progress(limb, TrainerMorphs.SHAPE) != BodyMorphState.MAX_PROGRESS) return false;
        return state.progress(BodyParts.FACE, Stretchers.SNOUT_SHAPE) == BodyMorphState.MAX_PROGRESS
                && state.progress(BodyParts.NECK, Stretchers.NECK_SHAPE) == BodyMorphState.MAX_PROGRESS
                && state.progress(BodyParts.TAIL, Stretchers.TAIL_SHAPE) == BodyMorphState.MAX_PROGRESS;
    }

    public static void register() {
        BodyMorphs.onChange(player -> {
            if (!(player instanceof ServerPlayerEntity serverPlayer) || !complete(player)) return;
            // Completion also retires a curse acquired before the final part grew.
            EffectManager.clearTransformativeEffect(player);
            InstinctUtils.clearInstinct(player);
            if (SscTransforms.transforming(player)) SscTransforms.cancel(serverPlayer);
        });
    }
}
