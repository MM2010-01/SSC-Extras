package sscextras.mixin;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.events.farm.FarmProtection;

@Mixin(FarmlandBlock.class)
public abstract class FarmTramplingMixin {
    @Inject(method = "onLandedUpon", at = @At("RETURN"))
    private void sscExtras$farmTrampling(World world, BlockState state, BlockPos pos, Entity entity, float fallDistance, CallbackInfo ci) {
        if (world instanceof ServerWorld server && entity instanceof net.minecraft.server.network.ServerPlayerEntity
                && state.isOf(Blocks.FARMLAND) && world.getBlockState(pos).isOf(Blocks.DIRT))
            FarmProtection.offence(server, entity, pos);
    }
}
