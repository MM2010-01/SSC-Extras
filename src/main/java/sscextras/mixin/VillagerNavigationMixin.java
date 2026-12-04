package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Set;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeNavigator;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.ChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.events.VillagerPaths;

@Mixin(EntityNavigation.class)
public abstract class VillagerNavigationMixin {
    @WrapOperation(method = "findPathToAny(Ljava/util/Set;IZIF)Lnet/minecraft/entity/ai/pathing/Path;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/ai/pathing/PathNodeNavigator;findPathToAny(Lnet/minecraft/world/chunk/ChunkCache;Lnet/minecraft/entity/mob/MobEntity;Ljava/util/Set;FIF)Lnet/minecraft/entity/ai/pathing/Path;"))
    private Path sscExtras$villagerPath(PathNodeNavigator navigator, ChunkCache world, MobEntity mob,
            Set<BlockPos> targets, float range, int distance, float multiplier, Operation<Path> original) {
        if (mob instanceof VillagerEntity villager && !mob.getWorld().isClient
                && ((EntityNavigation)(Object)this).getNodeMaker() instanceof VillagerPaths.Nodes nodes)
            return VillagerPaths.find(nodes, villager, targets,
                    () -> original.call(navigator, world, mob, targets, range, distance, multiplier));
        return original.call(navigator, world, mob, targets, range, distance, multiplier);
    }
}
