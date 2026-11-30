package sscextras.entities.player;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.onixary.shapeShifterCurseFabric.networking.ModPacketsS2CServer;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import sscextras.mixin.TransformManagerAccessor;

/** Access to SSC's existing transition owner; no additional timer, state map or history. */
public final class SscTransforms {
    private SscTransforms() { }

    /** Logical server only. The returned object belongs to SSC. */
    public static TransformManager.PlayerTransformData data(PlayerEntity player) {
        return TransformManagerAccessor.sscExtras$getPlayerData(player);
    }

    public static boolean transforming(PlayerEntity player) {
        if (player.getWorld().isClient)
            return net.onixary.shapeShifterCurseFabric.client.ShapeShifterCurseFabricClient.isClientTransforming(player.getUuid());
        return PlayerFormComponent.COMPONENT.get(player).transformTargetForm != null
                || data(player).transformTimer >= 0;
    }

    public static void clearMoonInfluence(PlayerFormComponent component) {
        component.isCursedMoonApplied = false;
        component.lastTransformByCure = false;
        component.BeforeCursedMoonAppliedForm = null;
        component.AfterCursedMoonAppliedForm = null;
    }

    /** Cancel pending/in-progress work without packets, for the pre-packet respawn copy phase. */
    public static void reset(PlayerEntity player) {
        if (player.getWorld().isClient) return;
        var transition = data(player);
        transition.player = player;
        transition.transformTimer = -1;
        transition.transformStartForm = null;
        transition.transformEndForm = null;
        transition.onTransformComplete = null;
        PlayerFormComponent.COMPONENT.get(player).transformTargetForm = null;
        InstinctUtils.playerInstinctLock.remove(player.getUuid());
    }

    /** Release this player's native transition and movement presentation, preserving current form/history. */
    public static void cancel(ServerPlayerEntity player) {
        reset(player);
        PlayerFormComponent.COMPONENT.sync(player);
        ModPacketsS2CServer.sendTransformState(player, false, null, null);
        ModPacketsS2CServer.sendNoMoveTick(player, 0);
        ModPacketsS2CServer.sendNoJumpTick(player, 0);
        TransformManager.sendClientFirstPersonReset(player);
    }
}
