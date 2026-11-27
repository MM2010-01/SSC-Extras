package sscextras.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.player.bodymorph.PawPads;

@Mixin(Entity.class)
public abstract class DrakeFarmlandStepMixin {
    @Inject(method = "playStepSounds", at = @At("HEAD"))
    private void sscExtras$tillSoil(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (state.getBlock() instanceof FarmlandBlock && (Object)this instanceof ServerPlayerEntity player)
            PawPads.till(player, pos);
    }
}
