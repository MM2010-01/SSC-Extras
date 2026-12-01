package sscextras.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.entities.player.PlayerControl;
import sscextras.events.farm.FarmCommands;

@Mixin(ServerPlayerEntity.class)
public abstract class GuardianFallMixin {
    @Inject(method = "fall", at = @At("HEAD"))
    private void sscExtras$serverOwnedLanding(double heightDifference, boolean onGround, BlockState block,
                                              BlockPos landedPosition, CallbackInfo ci) {
        var player = (ServerPlayerEntity)(Object)this;
        var state = RuneboundGuardian.state(player);
        // These movement owners reject the client packets that normally report player falls.
        if (PlayerControl.owns(player, FarmCommands.CONTROL) || (state.deactivated && !state.detached && state.ritualTicks == 0))
            player.handleFall(0, heightDifference, 0, onGround);
    }
}
