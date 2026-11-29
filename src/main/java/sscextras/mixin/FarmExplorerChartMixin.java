package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.item.FilledMapItem;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.events.farm.FarmExplorerChart;

@Mixin(FilledMapItem.class)
public abstract class FarmExplorerChartMixin {
    @WrapOperation(method = "fillExplorationMap", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ServerWorld;getBiome(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/registry/entry/RegistryEntry;"))
    private static RegistryEntry<Biome> sscExtras$chartBiome(ServerWorld world, BlockPos pos, Operation<RegistryEntry<Biome>> original) {
        var biome = FarmExplorerChart.sampledBiome(world, pos);
        return biome != null ? biome : original.call(world, pos);
    }
}
