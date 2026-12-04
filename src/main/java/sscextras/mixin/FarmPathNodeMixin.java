package sscextras.mixin;

import net.minecraft.block.TrapdoorBlock;
import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import net.minecraft.entity.ai.pathing.PathNodeMaker;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.events.VillagerPaths;

/** Use the farm's public aisles and respect the actual collision of thin panels. */
@Mixin(LandPathNodeMaker.class)
public abstract class FarmPathNodeMixin extends PathNodeMaker implements VillagerPaths.Nodes {
    @Shadow protected abstract double getFeetY(BlockPos pos);
    @Unique private VillagerPaths sscExtras$paths;
    @Override public void sscExtras$villagerPaths(VillagerPaths paths) { sscExtras$paths = paths; }

    @Inject(method="isValidAdjacentSuccessor", at=@At("RETURN"), cancellable=true)
    private void sscExtras$panelEdge(PathNode next, PathNode from, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && !sscExtras$panelClear(from, next)) result.setReturnValue(false);
    }

    @Inject(method="isValidDiagonalSuccessor", at=@At("RETURN"), cancellable=true)
    private void sscExtras$panelDiagonal(PathNode from, PathNode side, PathNode other, PathNode next,
                                         CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && !sscExtras$panelClear(from, next)) result.setReturnValue(false);
    }

    private boolean sscExtras$panelClear(PathNode from, PathNode next) {
        if (sscExtras$paths != null && !sscExtras$paths.allows(cachedWorld, from, next)) return false;
        if (!(entity instanceof VillagerEntity farmer) || !entity.getCommandTags().contains("ssc_extras_farm_farmer")) return true;
        // The native nodes already determine valid steps and openable doors. Only the
        // vertical trapdoor shapes need this edge check; blocking their entire cell
        // also blocks the farmhouse's usable upstairs corridor alongside the panels.
        double y = Math.max(getFeetY(new BlockPos(from.x,from.y,from.z)), getFeetY(new BlockPos(next.x,next.y,next.z)));
        double radius = entity.getWidth() / 2.0;
        var swept = new Box(Math.min(from.x,next.x)+.5-radius, y+.001, Math.min(from.z,next.z)+.5-radius,
                Math.max(from.x,next.x)+.5+radius, y+entity.getHeight()-.002, Math.max(from.z,next.z)+.5+radius);
        for (var pos : BlockPos.iterate(BlockPos.ofFloored(swept.minX,swept.minY,swept.minZ),
                BlockPos.ofFloored(swept.maxX,swept.maxY,swept.maxZ))) {
            var state = cachedWorld.getBlockState(pos);
            if (!(state.getBlock() instanceof TrapdoorBlock) || !state.get(TrapdoorBlock.OPEN)) continue;
            for (var shape : state.getCollisionShape(cachedWorld,pos).getBoundingBoxes())
                if (shape.offset(pos).intersects(swept)) return false;
        }
        var farm = sscextras.events.farm.FarmStorage.data(farmer).farm;
        if (farm != null && next.penalty >= 0 && farm.behindStalls(next.x, next.z))
            next.penalty = Math.max(next.penalty, 8);
        return true;
    }
}
