package sscextras.farm;

import net.minecraft.block.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.petrification.Petrification;

/** Operates the user's authored redstone chamber; native redstone and fluid ticks fill and drain it. */
public final class FarmChamber {
    public static final BlockPos CENTER = new BlockPos(127,4,26);
    public static final BlockPos[] LEVERS = {new BlockPos(123,5,24), new BlockPos(131,5,24)};
    public static final BlockPos[] STATIONS = {new BlockPos(123,4,25), new BlockPos(131,4,25)};
    public static final BlockPos[] CARVERS = {new BlockPos(126,4,26), new BlockPos(128,4,26)};
    private FarmChamber() { }
    public static Vec3d center(FarmSite farm) { return Vec3d.ofBottomCenter(farm.at(CENTER)); }
    public static boolean intact(ServerWorld world, FarmSite farm) {
        for (var lever : LEVERS) if (!world.isChunkLoaded(farm.at(lever)) || !(world.getBlockState(farm.at(lever)).getBlock() instanceof LeverBlock)) return false;
        for (int x = 126; x <= 128; x++) if (!(world.getBlockState(farm.at(new BlockPos(x,4,28))).getBlock() instanceof FenceGateBlock)) return false;
        return true;
    }
    public static void gates(ServerWorld world, FarmSite farm, boolean open) {
        for (int x = 126; x <= 128; x++) {
            var pos = farm.at(new BlockPos(x,4,28)); var state = world.getBlockState(pos);
            if (state.getBlock() instanceof FenceGateBlock && state.get(FenceGateBlock.OPEN) != open)
                world.setBlockState(pos, state.with(FenceGateBlock.OPEN, open), 3);
        }
    }
    public static boolean lever(ServerWorld world, FarmSite farm, int index, boolean powered, VillagerEntity worker) {
        var pos = farm.at(LEVERS[index]); var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof LeverBlock lever)) return false;
        if (state.get(LeverBlock.POWERED) == powered) return true;
        if (worker != null && (worker.squaredDistanceTo(Vec3d.ofCenter(pos)) > 9 || !worker.isAlive())) return false;
        lever.togglePower(state, world, pos);
        if (worker != null) worker.swingHand(Hand.MAIN_HAND);
        world.playSound(null, pos, net.minecraft.sound.SoundEvents.BLOCK_LEVER_CLICK,
                net.minecraft.sound.SoundCategory.BLOCKS, .3f, powered ? .6f : .5f);
        return true;
    }
    public static boolean clear(ServerWorld world, FarmSite farm) {
        for (var pos : BlockPos.iterate(farm.at(new BlockPos(126,4,25)), farm.at(new BlockPos(128,7,27))))
            if (!world.isChunkLoaded(pos) || world.getFluidState(pos).isIn(Petrification.FLUIDS)) return false;
        return true;
    }
    public static void reset(ServerWorld world, FarmSite farm) {
        if (!intact(world, farm)) return;
        for (int i = 0; i < LEVERS.length; i++) lever(world, farm, i, false, null);
    }
}
