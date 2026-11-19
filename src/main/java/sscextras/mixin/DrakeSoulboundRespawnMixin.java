package sscextras.mixin;

import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.events.drakes.DrakeSoulbinding;

@Mixin(PlayerManager.class)
public abstract class DrakeSoulboundRespawnMixin {
    @Inject(method = "respawnPlayer", at = @At("HEAD"))
    private void sscExtras$prepareRespawn(ServerPlayerEntity player, boolean alive, CallbackInfoReturnable<ServerPlayerEntity> cir) {
        sscextras.entities.player.PlayerControl.clear(player);
        sscextras.entities.player.PlayerStance.clear(player);
        DrakeSoulbinding.beforeRespawn(player, alive);
    }

    @Inject(method = "respawnPlayer", at = @At("RETURN"))
    private void sscExtras$restoreSoul(ServerPlayerEntity oldPlayer, boolean alive, CallbackInfoReturnable<ServerPlayerEntity> cir) {
        sscextras.events.drakes.DrakeFeralization.copyMind(oldPlayer, cir.getReturnValue());
        DrakeSoulbinding.afterRespawn(cir.getReturnValue(), alive);
        sscextras.events.drakes.DrakeFeralization.afterRespawn(cir.getReturnValue(), alive);
        if (!alive) {
            var player = cir.getReturnValue();
            if (player.getWorld().getGameRules().getBoolean(sscextras.config.SscExtrasGameRules.RESPAWN_RESET_INT)) {
                // Body/feral cleanup may restore a baseline; inherit the exact previous reserve instead.
                sscextras.entities.player.PlayerMind.copy(oldPlayer, player);
                sscextras.entities.player.PlayerMind.refresh(player);
            } else sscextras.entities.player.PlayerMind.reset(player);
        }
    }
}
