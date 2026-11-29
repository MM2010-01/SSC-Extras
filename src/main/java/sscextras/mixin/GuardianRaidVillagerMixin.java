package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.ai.brain.task.HideInHomeTask;
import net.minecraft.entity.ai.brain.task.SingleTickTask;
import net.minecraft.entity.ai.brain.task.TaskTriggerer;
import net.minecraft.entity.ai.brain.task.VillagerTaskListProvider;
import net.minecraft.entity.ai.brain.task.VillagerWalkTowardsTask;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.poi.PointOfInterestTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.entities.guardian.GuardianRaids;
import sscextras.events.guardian.GuardianVillages;

@Mixin(VillagerTaskListProvider.class)
public abstract class GuardianRaidVillagerMixin {
    @ModifyExpressionValue(method = "createPreRaidTasks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/ai/brain/task/Tasks;pickRandomly(Ljava/util/List;)Lnet/minecraft/entity/ai/brain/task/SingleTickTask;"))
    private static SingleTickTask<VillagerEntity> sscextras$shelterDuringWarning(SingleTickTask<VillagerEntity> gathering,
            VillagerProfession profession, float speed) {
        return sscextras$shelter(gathering, speed);
    }

    @ModifyExpressionValue(method = "createRaidTasks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/ai/brain/task/HideInHomeTask;create(IFI)Lnet/minecraft/entity/ai/brain/task/SingleTickTask;"))
    private static SingleTickTask<VillagerEntity> sscextras$shelterDuringWave(SingleTickTask<LivingEntity> hiding,
            VillagerProfession profession, float speed) {
        return sscextras$shelter(hiding, speed);
    }

    @Unique
    private static SingleTickTask<VillagerEntity> sscextras$shelter(SingleTickTask<? super VillagerEntity> vanilla, float speed) {
        var goHome = VillagerWalkTowardsTask.create(MemoryModuleType.HOME, speed * 1.4f, 1, 150, 1200);
        var fallback = HideInHomeTask.create(GuardianVillages.RADIUS, speed * 1.4f, 1);
        return TaskTriggerer.task(context -> context.point((world, villager, time) -> {
            if (!GuardianRaids.ongoingAt(world, villager.getBlockPos())) return vanilla.trigger(world, villager, time);
            var brain = villager.getBrain();
            var home = brain.getOptionalMemory(MemoryModuleType.HOME).orElse(null);
            if (home == null || !home.getDimension().equals(world.getRegistryKey())
                    || !world.getPointOfInterestStorage().hasTypeAt(PointOfInterestTypes.HOME, home.getPos()))
                return fallback.trigger(world, villager, time);
            if (!brain.hasMemoryModuleWithValue(MemoryModuleType.HIDING_PLACE, home))
                brain.remember(MemoryModuleType.HIDING_PLACE, home);
            var current = brain.getOptionalMemory(MemoryModuleType.WALK_TARGET).orElse(null);
            // For farther destinations the native home task chooses intermediate waypoints.
            if (current != null && villager.getBlockPos().getManhattanDistance(home.getPos()) <= 150
                    && !current.getLookTarget().getBlockPos().equals(home.getPos())) brain.forget(MemoryModuleType.WALK_TARGET);
            return goHome.trigger(world, villager, time);
        }));
    }
}
