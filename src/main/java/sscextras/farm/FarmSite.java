package sscextras.farm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import sscextras.drake.DrakeOutpostOwnership;
import sscextras.events.NpcEvent;
import sscextras.guardian.GuardianPedestal;

/** Coordinates of one authored farm. Entity/piece NBT owns persistence; this record owns no ticker. */
public record FarmSite(BlockPos origin) {
    public FarmSite { origin = origin.toImmutable(); }
    public BlockPos at(BlockPos local) { return origin.add(local); }
    public BlockBox bounds() {
        return new BlockBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + DrakeFarmLayout.WIDTH - 1, origin.getY() + DrakeFarmLayout.HEIGHT - 1,
                origin.getZ() + DrakeFarmLayout.DEPTH - 1);
    }
    public Box area() { return Box.from(bounds()); }
    public boolean contains(BlockPos pos) { return bounds().contains(pos); }
    public boolean pursuitRange(Vec3d pos) { return area().expand(32).contains(pos); }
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
