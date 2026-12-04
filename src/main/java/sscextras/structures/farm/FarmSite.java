package sscextras.structures.farm;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.NpcEvent;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.events.farm.FarmConversions;
import sscextras.events.farm.FarmConversionState;

/** Coordinates of one authored farm. Entity/piece NBT owns persistence; this record owns no ticker. */
public record FarmSite(BlockPos origin) {
    public FarmSite { origin = origin.toImmutable(); }
    static Stream<FarmSite> registered(ServerWorld world) {
        return FarmConversionState.get(world.getServer()).plots.keySet().stream()
                .filter(site -> site.getDimension().equals(world.getRegistryKey()))
                .map(site -> new FarmSite(site.getPos()));
    }
    static FarmSite fromStart(StructureStart start) {
        if (start != null) for (var piece : start.getChildren())
            if (piece instanceof DrakeFarmPiece tile) return tile.farm();
        return null;
    }
    /** Resolve placed farms from their saved land, and legacy generated farms from their native pieces. */
    public static FarmSite containing(ServerWorld world, BlockPos pos) {
        var registered = registered(world).filter(farm -> farm.contains(pos)).findFirst();
        if (registered.isPresent()) return registered.get();
        for (var start : world.getStructureAccessor().getStructureStarts(new net.minecraft.util.math.ChunkPos(pos),
                structure -> structure instanceof DrakeFarmStructure)) {
            var farm = fromStart(start);
            if (farm != null && farm.contains(pos)) return farm;
        }
        return null;
    }
    public BlockPos at(BlockPos local) { return origin.add(local); }
    /** Middle of the south perimeter opening between the two stone gateposts, facing north into the fields. */
    public BlockPos frontGate() { return origin.add(10, 3, 173); }
    public BlockBox bounds() {
        return new BlockBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + DrakeFarmLayout.WIDTH - 1, origin.getY() + DrakeFarmLayout.HEIGHT - 1,
                origin.getZ() + DrakeFarmLayout.DEPTH - 1);
    }
    public Box area() { return Box.from(bounds()); }
    public boolean contains(BlockPos pos) { return bounds().contains(pos); }
    /** The service strip north of the shared rear wall of the stable and pen, in all authored layouts. */
    public boolean behindStalls(int x, int z) {
        int localX = x - origin.getX(), localZ = z - origin.getZ();
        return localX >= 40 && localX <= 108 && localZ >= 0 && localZ < 18;
    }
    /** First row shared by all bays, just south of the gates or long cart dividers. */
    public int stallFront(int version) { return origin.getZ() + (version < 4 ? 24 : 36); }
    /** A ground-level stall interior, or -1 on the public aisle and elsewhere. */
    public int stallAt(int version, BlockPos pos) {
        int y = pos.getY() - origin.getY();
        if (y < 2 || y > 4 || pos.getZ() < origin.getZ() + 19 || pos.getZ() >= stallFront(version)) return -1;
        int x = pos.getX() - origin.getX();
        for (int i = 0; i < DrakeFarmLayout.WORKER_HOMES.length; i++) {
            int center = DrakeFarmLayout.workerHome(version, i).getX();
            int width = version < 4 ? 2 : version == 4 && i > 0 ? 7 : 6;
            if (x >= center - width / 2 && x < center + (width + 1) / 2) return i;
        }
        return -1;
    }
    public boolean pursuitRange(Vec3d pos) { return area().expand(32).contains(pos); }
    public boolean insideFarmhouse(Vec3d position) {
        for (var room : DrakeFarmLayout.FARMHOUSE_INTERIORS) if (room.offset(origin).contains(position)) return true;
        return false;
    }
    public List<BlockPos> waitingPlaces() {
        var result = new ArrayList<BlockPos>();
        var min = at(DrakeFarmLayout.WAITING_MIN); var max = at(DrakeFarmLayout.WAITING_MAX);
        for (int x = min.getX() + 1; x < max.getX(); x++)
            for (int z = min.getZ() + 1; z < max.getZ(); z++) result.add(new BlockPos(x, min.getY(), z));
        return result;
    }
    public static Vec3d waitingPosition(ServerWorld world, BlockPos floor) {
        var shape = world.getBlockState(floor).getCollisionShape(world, floor);
        return Vec3d.ofBottomCenter(floor).add(0, shape.isEmpty() ? 1 : shape.getMax(Direction.Axis.Y), 0);
    }
    /** Authored three-wide south entrance, shared by compact and expanded farms. */
    public List<BlockPos> waitingGates() {
        return List.of(at(new BlockPos(99,3,36)), at(new BlockPos(100,3,36)), at(new BlockPos(101,3,36)));
    }
    public Vec3d waitingApproach() { return Vec3d.ofBottomCenter(at(new BlockPos(100,3,38))); }
    public boolean closeWaitingGates(net.minecraft.entity.mob.MobEntity handler) {
        boolean closed = true;
        for (var gate : waitingGates()) closed &= sscextras.events.VillagerWork.closeGate(handler, gate);
        return closed;
    }
    /** Approach a trainee through the real south gate before feeding or attaching an escort lead. */
    public boolean approachTrainee(net.minecraft.entity.passive.VillagerEntity farmer, LivingEntity trainee, double speed) {
        FarmMaintenance.correctEntrance((ServerWorld)farmer.getWorld(), this);
        if (FarmConversions.detained(trainee, this) && !FarmConversions.detained(farmer, this)) {
            var inside = waitingApproach().add(0,0,-4);
            boolean closed = waitingGates().stream().anyMatch(pos -> {
                var state = farmer.getWorld().getBlockState(pos);
                return state.getBlock() instanceof net.minecraft.block.FenceGateBlock
                        && !state.get(net.minecraft.block.FenceGateBlock.OPEN);
            });
            if (closed || farmer.squaredDistanceTo(inside) > 36) {
                var approach = waitingApproach().add(0,0,-1);
                // Native path completion may stop outside the tighter working-station
                // radius. This radius still puts all three gates within arm's reach.
                if (farmer.squaredDistanceTo(approach) >= 2.25
                        && !sscextras.events.VillagerWork.walk(farmer, approach, speed,
                        sscextras.events.VillagerWork.Recovery.NONE)) return false;
                boolean opened = true;
                for (var gate : waitingGates()) opened &= sscextras.events.VillagerWork.openGate(farmer, gate);
                if (!opened) return false;
            }
            sscextras.events.VillagerWork.walk(farmer, inside, speed, sscextras.events.VillagerWork.Recovery.NONE);
            return false;
        }
        if (FarmConversions.detained(trainee, this) && FarmConversions.detained(farmer, this))
            closeWaitingGates(farmer);
        if (farmer.squaredDistanceTo(trainee) <= 4 && farmer.canSee(trainee)) {
            farmer.getNavigation().stop(); farmer.getLookControl().lookAt(trainee); return true;
        }
        sscextras.events.VillagerWork.walk(farmer, trainee.getPos(), speed, sscextras.events.VillagerWork.Recovery.NONE);
        return false;
    }
    public boolean waitingClear(ServerWorld world, BlockPos floor, ServerPlayerEntity player, NpcEvent event) {
        if (!contains(floor) || !world.isChunkLoaded(floor) || !world.getBlockState(floor).isOf(Blocks.MUD)) return false;
        var assignments = DrakeOutpostOwnership.get(world.getServer()).assignments();
        var reservation = assignments.owner(GuardianPedestal.reservation(world, floor));
        if (reservation != null && reservation != event) return false;
        var feet = waitingPosition(world, floor);
        var box = player.getBoundingBox().offset(feet.subtract(player.getPos()));
        return world.isSpaceEmpty(player, box) && world.getEntitiesByClass(LivingEntity.class, box.expand(.1),
                e -> e != player && e.isAlive() && !e.isSpectator()
                        && !(event != null && assignments.owner(e.getUuid()) == event)).isEmpty();
    }
    /** Walkable lane destinations keep patrols out of the crops and inside this farm. */
    public Vec3d patrol(net.minecraft.util.math.random.Random random) {
        int[] lanes = {11, 71, 129, 187};
        int[] crossings = {47, 109, 167};
        return Vec3d.ofBottomCenter(origin.add(lanes[random.nextInt(lanes.length)], 3,
                crossings[random.nextInt(crossings.length)]));
    }
}
