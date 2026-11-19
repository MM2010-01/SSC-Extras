package sscextras.blocks;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Shared rectangular platform layout; the owning block retains interactions, drops and saved state. */
public final class PlatformFootprint {
    private final int width, depth;
    private final double height;
    private final IntProperty part;
    private final DirectionProperty facing;

    public PlatformFootprint(int width, int depth, double height, IntProperty part, DirectionProperty facing) {
        this.width = width; this.depth = depth; this.height = height; this.part = part; this.facing = facing;
    }
    public int size() { return width * depth; }
    public Direction facing(BlockState state) { return facing == null ? Direction.NORTH : state.get(facing); }
    public BlockPos part(BlockPos corner, BlockState state, int index) {
        var front = facing(state);
        return corner.offset(front.rotateYClockwise(), index % width).offset(front.getOpposite(), index / width);
    }
    public BlockPos corner(BlockPos pos, BlockState state) {
        return pos.subtract(part(BlockPos.ORIGIN, state, state.get(part)));
    }
    public Vec3d center(BlockPos corner, BlockState state) {
        var right = facing(state).rotateYClockwise(); var back = facing(state).getOpposite();
        return Vec3d.ofBottomCenter(corner).add(right.getOffsetX() * (width - 1) * .5 + back.getOffsetX() * (depth - 1) * .5,
                height, right.getOffsetZ() * (width - 1) * .5 + back.getOffsetZ() * (depth - 1) * .5);
    }
    public Box surface(BlockPos corner, BlockState state, double clearance) {
        var far = part(corner, state, size() - 1);
        return new Box(Math.min(corner.getX(), far.getX()), corner.getY() + height, Math.min(corner.getZ(), far.getZ()),
                Math.max(corner.getX(), far.getX()) + 1, corner.getY() + height + clearance, Math.max(corner.getZ(), far.getZ()) + 1);
    }
    private boolean matches(BlockState state, BlockState template, int index) {
        return state.isOf(template.getBlock()) && state.get(part) == index && facing(state) == facing(template);
    }
    public boolean intact(World world, BlockPos corner, BlockState template) {
        for (int i = 0; i < size(); i++) if (!matches(world.getBlockState(part(corner, template, i)), template, i)) return false;
        return true;
    }
    public boolean canPlace(ItemPlacementContext context, BlockState state) {
        var world = context.getWorld(); var corner = context.getBlockPos();
        for (int i = 0; i < size(); i++) {
            var pos = part(corner, state, i);
            if (!world.getWorldBorder().contains(pos) || !world.getBlockState(pos).canReplace(context)
                    || !world.getBlockState(pos.down()).isSideSolidFullSquare(world, pos.down(), Direction.UP)) return false;
        }
        return true;
    }
    /** Called after native BlockItem placement has installed part zero. */
    public void complete(World world, BlockPos corner, BlockState state) {
        if (world.isClient) return;
        for (int i = 1; i < size(); i++) world.setBlockState(part(corner, state, i), state.with(part, i), Block.NOTIFY_LISTENERS);
        for (int i = 0; i < size(); i++) world.updateNeighbors(part(corner, state, i), state.getBlock());
    }
    /** Removing companion blocks produces no extra drops and never removes a neighboring platform's parts. */
    public void removeOthers(World world, BlockPos removed, BlockState state) {
        if (world.isClient) return;
        var corner = corner(removed, state);
        for (int i = 0; i < size(); i++) {
            var pos = part(corner, state, i);
            if (!pos.equals(removed) && matches(world.getBlockState(pos), state, i)) world.removeBlock(pos, false);
        }
    }
}
