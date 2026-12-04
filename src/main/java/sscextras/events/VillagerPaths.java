package sscextras.events;

import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.events.farm.FarmPlots;
import sscextras.events.farm.FarmStorage;
import sscextras.structures.farm.FarmSite;

/** Preferences for a single native villager land search, including multi-target POI searches. */
public final class VillagerPaths {
    public interface Nodes {
        void sscExtras$villagerPaths(VillagerPaths paths);
    }

    private final FarmSite farm;
    private final int version;
    private int targetStalls;
    private boolean skippedPedestal, allowPedestal;

    private VillagerPaths(VillagerEntity villager, Set<BlockPos> targets) {
        farm = FarmStorage.isFarmer(villager) ? FarmStorage.data(villager).farm : null;
        version = farm == null ? 0 : FarmPlots.layoutVersion((ServerWorld)villager.getWorld(), farm);
        if (farm != null) for (var target : targets) {
            int stall = farm.stallAt(version, target);
            if (stall >= 0) targetStalls |= 1 << stall;
        }
    }

    public static Path find(Nodes nodes, VillagerEntity villager, Set<BlockPos> targets, Supplier<Path> search) {
        var routes = new VillagerPaths(villager, targets);
        nodes.sscExtras$villagerPaths(routes);
        try {
            var around = search.get();
            if (!routes.skippedPedestal || around != null && around.reachesTarget()) return around;
            routes.allowPedestal = true;
            var over = search.get();
            // For a distant target, keep the detour unless crossing actually gets closer.
            return over != null && (around == null || over.reachesTarget()
                    || over.getManhattanDistanceFromTarget() < around.getManhattanDistanceFromTarget()) ? over : around;
        } finally {
            nodes.sscExtras$villagerPaths(null);
        }
    }

    public boolean allows(BlockView world, PathNode from, PathNode next) {
        var pos = next.getBlockPos();
        var floor = world.getBlockState(pos.down());
        if (!allowPedestal && floor.isOf(GuardianPedestal.BLOCK)
                && !world.getBlockState(from.getBlockPos().down()).isOf(GuardianPedestal.BLOCK)) {
            skippedPedestal = true;
            return false;
        }
        if (farm == null) return true;
        // Leave an accidental wet start via any dry bank. Waterlogged paths remain walkable.
        if ((floor.isOf(Blocks.WATER) || world.getBlockState(pos).isOf(Blocks.WATER)) && farm.contains(pos)) return false;
        int stall = farm.stallAt(version, pos);
        // A partial path towards a distant target can otherwise end deep inside the wrong bay.
        return stall < 0 || (targetStalls & (1 << stall)) != 0 || stall == farm.stallAt(version, from.getBlockPos());
    }
}
