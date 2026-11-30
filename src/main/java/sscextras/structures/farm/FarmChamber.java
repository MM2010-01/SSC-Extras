package sscextras.structures.farm;

import net.minecraft.block.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.entities.petrification.Petrification;

/** Operates the user's authored redstone chamber; native redstone and fluid ticks fill and drain it. */
public final class FarmChamber {
    public static final BlockPos CENTER = new BlockPos(127,4,26);
    public static final BlockPos TIE = new BlockPos(127,4,24);
    public static final BlockPos GUIDE = new BlockPos(127,4,29);
    public static final Direction CARVING_FACING = Direction.SOUTH;
    public static final BlockPos[] LEVERS = {new BlockPos(123,5,24), new BlockPos(131,5,24)};
    public static final BlockPos[] STATIONS = {new BlockPos(123,4,25), new BlockPos(131,4,25)};
    public static final BlockPos[] CARVERS = {new BlockPos(126,4,26), new BlockPos(128,4,26)};
    private FarmChamber() { }
    public static Vec3d center(FarmSite farm) { return Vec3d.ofBottomCenter(farm.at(CENTER)); }
    /** The workshop's only ground-level opening is its south doorway. */
    public static Vec3d entrance(FarmSite farm) { return Vec3d.ofBottomCenter(farm.at(new BlockPos(127,3,40))); }
    public static boolean outsideWorkshop(FarmSite farm, BlockPos pos) {
        var local = pos.subtract(farm.origin());
        return local.getX() < 119 || local.getX() > 135 || local.getZ() < 22 || local.getZ() > 36;
    }
    public static Vec3d aisle(FarmSite farm) { return Vec3d.ofBottomCenter(farm.at(new BlockPos(127,3,31))); }
    /** The low chamber doorway fits the drake; its taller carrier puts it down from the outside stair. */
    public static Vec3d threshold(FarmSite farm) { return Vec3d.ofBottomCenter(farm.at(GUIDE)); }
    public static Vec3d delivery(FarmSite farm) { return center(farm).add(0,0,.75); }
    public static boolean vacant(net.minecraft.server.network.ServerPlayerEntity player, FarmSite farm, sscextras.events.NpcEvent event) {
        return available(player, farm, event) && player.getWorld().isSpaceEmpty(player,
                player.getBoundingBox().offset(delivery(farm).subtract(player.getPos())));
    }
    /** Staffing/escort can begin before the drake crouches on a lead. A carrier also needs drop clearance. */
    public static boolean available(net.minecraft.server.network.ServerPlayerEntity player, FarmSite farm, sscextras.events.NpcEvent event) {
        var world = player.getServerWorld();
        if (!intact(world, farm) || !world.getBlockState(farm.at(TIE)).isIn(net.minecraft.registry.tag.BlockTags.FENCES)) return false;
        var assignments = sscextras.events.drakes.DrakeOutpostOwnership.get(player.getServer()).assignments();
        var owner = assignments.owner(sscextras.blocks.pedestal.GuardianPedestal.reservation(world, farm.at(CENTER)));
        if (owner != null && owner != event) return false;
        var box = player.getBoundingBox().offset(delivery(farm).subtract(player.getPos()));
        return world.getEntitiesByClass(net.minecraft.entity.LivingEntity.class, box.expand(.1),
                e -> e != player && e.isAlive() && !e.isSpectator() && !(event != null && assignments.owner(e.getUuid()) == event)).isEmpty()
                && world.getPlayers(p -> p != player && p.isAlive() && !p.isSpectator() && p.getBoundingBox().intersects(box)).isEmpty();
    }
    /** Uses the existing authored fence and the common saved player leash, never a second tether. */
    public static boolean tie(net.minecraft.server.network.ServerPlayerEntity player, FarmSite farm) {
        var pos = farm.at(TIE);
        if (!player.getWorld().getBlockState(pos).isIn(net.minecraft.registry.tag.BlockTags.FENCES)) return false;
        var knot = net.minecraft.entity.decoration.LeashKnotEntity.getOrCreate(player.getWorld(), pos);
        return sscextras.events.drakes.DrakeLeashing.holder(player) == knot || sscextras.events.drakes.DrakeLeashing.attach(player, knot);
    }
    public static void untie(net.minecraft.server.network.ServerPlayerEntity player, FarmSite farm) {
        if (tied(player, farm)) sscextras.events.drakes.DrakeLeashing.detach(player, false);
    }
    public static boolean tied(net.minecraft.server.network.ServerPlayerEntity player, FarmSite farm) {
        return sscextras.events.drakes.DrakeLeashing.holder(player) instanceof net.minecraft.entity.decoration.LeashKnotEntity knot
                && knot.getDecorationBlockPos().equals(farm.at(TIE));
    }
    public static boolean contains(net.minecraft.entity.Entity entity, FarmSite farm) {
        var bounds = entity.getBoundingBox(); var origin = farm.origin();
        return bounds.minX >= origin.getX() + 126 && bounds.maxX <= origin.getX() + 129
                && bounds.minZ >= origin.getZ() + 25 && bounds.maxZ <= origin.getZ() + 28
                && bounds.minY >= origin.getY() + 3.9;
    }
    public static boolean intact(ServerWorld world, FarmSite farm) {
        if (!enclosed(world, farm)) return false;
        for (var lever : LEVERS) if (!(world.getBlockState(farm.at(lever)).getBlock() instanceof LeverBlock)) return false;
        return true;
    }
    /** The bucket can still serve a prepared chamber if its plumbing breaks after entry. */
    public static boolean enclosed(ServerWorld world, FarmSite farm) {
        for (var lever : LEVERS) if (!world.isChunkLoaded(farm.at(lever))) return false;
        for (int x = 126; x <= 128; x++) {
            var gate = farm.origin().add(x, 4, 28);
            if (!world.isChunkLoaded(gate) || !(world.getBlockState(gate).getBlock() instanceof FenceGateBlock)) return false;
        }
        return true;
    }
    public static void gates(ServerWorld world, FarmSite farm, boolean open) {
        for (int x = 126; x <= 128; x++) {
            var pos = farm.at(new BlockPos(x,4,28)); var state = world.getBlockState(pos);
            if (state.getBlock() instanceof FenceGateBlock && state.get(FenceGateBlock.OPEN) != open)
                world.setBlockState(pos, state.with(FenceGateBlock.OPEN, open), 3);
        }
    }
    public static boolean inLeverReach(BlockPos lever, Box worker) {
        var center = worker.getCenter();
        return Vec3d.ofCenter(lever).squaredDistanceTo(center.x, worker.minY, center.z) <= 9;
    }
    public static boolean lever(ServerWorld world, FarmSite farm, int index, boolean powered, VillagerEntity worker) {
        var pos = farm.at(LEVERS[index]);
        if (!world.isChunkLoaded(pos)) return false;
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof LeverBlock lever)) return !powered;
        if (state.get(LeverBlock.POWERED) == powered) return true;
        if (worker != null && (!worker.isAlive() || !inLeverReach(pos, worker.getBoundingBox()))) return false;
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
        for (int i = 0; i < LEVERS.length; i++) lever(world, farm, i, false, null);
    }
}
