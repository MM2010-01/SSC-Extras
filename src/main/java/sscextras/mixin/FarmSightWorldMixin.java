package sscextras.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.client.FarmSight;
import sscextras.client.RestrictedVision;

@Mixin(WorldRenderer.class)
public abstract class FarmSightWorldMixin {
    @Inject(method = "hasBlindnessOrDarkness", at = @At("HEAD"), cancellable = true)
    private void sscExtras$sealedSky(Camera camera, CallbackInfoReturnable<Boolean> cir) {
        if (RestrictedVision.eyeless()) cir.setReturnValue(true);
    }
    @Inject(method = "updateBlock", at = @At("HEAD"))
    private void sscExtras$updateField(BlockView world, BlockPos pos, BlockState oldState, BlockState newState, int flags, CallbackInfo ci) {
        FarmSight.blockChanged(pos, oldState, newState);
    }
}
