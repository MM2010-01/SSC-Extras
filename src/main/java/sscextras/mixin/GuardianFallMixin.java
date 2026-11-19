package sscextras.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.guardian.RuneboundGuardian;

@Mixin(ServerPlayerEntity.class)
public abstract class GuardianFallMixin {
    @Inject(method = "fall", at = @At("HEAD"))
    private void sscExtras$shutdownLanding(double heightDifference, boolean onGround, BlockState block,
                                          BlockPos landedPosition, CallbackInfo ci) {
        var player = (ServerPlayerEntity)(Object)this;
        var state = RuneboundGuardian.state(player);
        // Shutdown movement is server-owned and rejects the packets that normally report player falls.
        if (state.deactivated && !state.detached && state.ritualTicks == 0)
            player.handleFall(0, heightDifference, 0, onGround);
    }
}
