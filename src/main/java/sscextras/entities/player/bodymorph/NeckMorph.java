package sscextras.entities.player.bodymorph;

import net.minecraft.entity.EntityPose;
import net.minecraft.entity.player.PlayerEntity;
import sscextras.entities.player.PlayerStance;
import sscextras.items.morph.Stretchers;

/** Shared draconic-neck proportions for the actual head attachment, eye position and bounds. */
public final class NeckMorph {
    private NeckMorph() { }
    public static float amount(PlayerEntity player) {
        // Entity constructors query dimensions before the player's anatomy field exists.
        var state = BodyMorphState.get(player);
        return state != null && state.progress(BodyParts.NECK, Stretchers.NECK_SHAPE) > 0
                && Stretchers.originalBody(player)
                ? state.progress(BodyParts.NECK, Stretchers.NECK_SHAPE) / (float)BodyMorphState.MAX_PROGRESS : 0;
    }
    public static float rise(PlayerEntity player) {
        return PlayerStance.genericQuadruped(player) ? 2 : 4;
    }
    public static float forward(PlayerEntity player) {
        return PlayerStance.genericQuadruped(player) ? 5.2f : 3.3f;
    }
    public static float eyeLift(PlayerEntity player, EntityPose pose) {
        return pose == EntityPose.STANDING || pose == EntityPose.CROUCHING ? amount(player) * rise(player) / 16 : 0;
    }
}
