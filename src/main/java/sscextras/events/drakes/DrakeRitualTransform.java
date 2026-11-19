package sscextras.events.drakes;

import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.server.network.ServerPlayerEntity;
import sscextras.entities.player.SscTransforms;

public final class DrakeRitualTransform {
    private DrakeRitualTransform() { }

    public static void recover(ServerPlayerEntity player) {
        var claim = DrakeOutpostOwnership.claim(player);
        if (claim != null && (claim.soulbound || claim.feral || claim.ritualCheckpoint != null) && claim.attendants.isEmpty()
                && !SscTransforms.transforming(player)) finish(player);
    }

    public static void finish(ServerPlayerEntity player) {
        SscTransforms.cancel(player);
        // Also release immobilization left by a saved ritual from SSC 1.9.2.
        var slow = player.getStatusEffect(StatusEffects.SLOWNESS);
        if (slow != null && (slow.getAmplifier() == 245 || slow.getAmplifier() == 200))
            player.removeStatusEffect(StatusEffects.SLOWNESS);
    }
}
