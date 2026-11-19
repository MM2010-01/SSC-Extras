package sscextras.blocks.trashcan;

import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public final class TrashcanBlock extends BlockWithEntity {
    private static final VoxelShape SHAPE = VoxelShapes.union(
            Block.createCuboidShape(2, 2, 2, 14, 12, 14),
            Block.createCuboidShape(1.5, 0, 1.5, 14.5, 2, 14.5),
            Block.createCuboidShape(1, 12, 1, 15, 13, 15),
            Block.createCuboidShape(1.5, 13, 1.5, 14.5, 14, 14.5),
            Block.createCuboidShape(5, 14, 7, 6, 15, 9),
            Block.createCuboidShape(10, 14, 7, 11, 15, 9),
            Block.createCuboidShape(5, 15, 7, 11, 16, 9));
    public TrashcanBlock(Settings settings) { super(settings); }
    @Override public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) { return SHAPE; }
    @Override public BlockRenderType getRenderType(BlockState state) { return BlockRenderType.MODEL; }
    @Override public BlockEntity createBlockEntity(BlockPos pos, BlockState state) { return new TrashcanEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        return world.isClient ? null : checkType(type, Trashcan.ENTITY, TrashcanEntity::tick);
    }
    @Override public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!world.isClient && world.getBlockEntity(pos) instanceof TrashcanEntity trashcan) player.openHandledScreen(trashcan);
        return ActionResult.success(world.isClient);
    }
    @Override public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState next, boolean moved) {
        if (!state.isOf(next.getBlock()) && world.getBlockEntity(pos) instanceof TrashcanEntity trashcan) {
            ItemScatterer.spawn(world, pos, trashcan);
            world.updateComparators(pos, this);
        }
        super.onStateReplaced(state, world, pos, next, moved);
    }
}
