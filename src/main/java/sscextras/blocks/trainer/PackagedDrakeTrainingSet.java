package sscextras.blocks.trainer;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.*;
import net.minecraft.world.event.GameEvent;
import sscextras.entities.trainer.ThrownDrakeTrainingSet;
import sscextras.items.trainer.PackagedDrakeTrainingSetItem;
import sscextras.entities.trainer.EnchantedTrainingSet;
import sscextras.items.trainer.QuadrupedalTrainer;

/** A one-use physical package; the existing Drake training mob owns the deployed set. */
public final class PackagedDrakeTrainingSet extends Block {
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    public static final PackagedDrakeTrainingSet BLOCK = new PackagedDrakeTrainingSet();
    public static final Item ITEM = new PackagedDrakeTrainingSetItem();
    public static final EntityType<ThrownDrakeTrainingSet> PROJECTILE = FabricEntityTypeBuilder
            .<ThrownDrakeTrainingSet>create(SpawnGroup.MISC, ThrownDrakeTrainingSet::new)
            .dimensions(EntityDimensions.fixed(.25f, .25f)).trackRangeBlocks(64).trackedUpdateRate(10).build();
    private static final VoxelShape SHAPE = Block.createCuboidShape(4, 0, 4, 12, 8, 12);

    private PackagedDrakeTrainingSet() {
        super(Settings.copy(Blocks.IRON_BLOCK).strength(2, 6).nonOpaque());
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH));
    }
    public static void register() {
        var id = QuadrupedalTrainer.id("packaged_drake_training_set");
        Registry.register(Registries.BLOCK, id, BLOCK); Registry.register(Registries.ITEM, id, ITEM);
        Registry.register(Registries.ENTITY_TYPE, QuadrupedalTrainer.id("thrown_drake_training_set"), PROJECTILE);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(ITEM));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.REDSTONE).register(entries -> entries.add(ITEM));
    }
    @Override protected void appendProperties(StateManager.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getPlacementState(ItemPlacementContext context) {
        return getDefaultState().with(FACING, context.getHorizontalPlayerFacing().getOpposite());
    }
    @Override public BlockState rotate(BlockState state, BlockRotation rotation) { return state.with(FACING, rotation.rotate(state.get(FACING))); }
    @Override public BlockState mirror(BlockState state, BlockMirror mirror) { return state.rotate(mirror.getRotation(state.get(FACING))); }
    @Override public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) { return SHAPE; }
    @Override public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (player.isSpectator()) return ActionResult.PASS;
        if (world instanceof ServerWorld server && !deploy(server, pos))
            player.sendMessage(Text.translatable(world.getDifficulty() == Difficulty.PEACEFUL
                    ? "message.ssc-extras.packaged_drake_training_set.peaceful" : "message.ssc-extras.packaged_drake_training_set.blocked"), true);
        return ActionResult.success(world.isClient);
    }
    @Override public void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState old, boolean notify) {
        if (!old.isOf(this)) schedule(world, pos);
    }
    @Override public void neighborUpdate(BlockState state, World world, BlockPos pos, Block source, BlockPos sourcePos, boolean notify) {
        schedule(world, pos);
    }
    private void schedule(World world, BlockPos pos) {
        if (!world.isClient && world.isReceivingRedstonePower(pos)) world.scheduleBlockTick(pos, this, 1);
    }
    @Override public void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        if (world.isReceivingRedstonePower(pos)) deploy(world, pos);
    }
    /** Server-only shared activation for hand use and native redstone block ticks. */
    public static boolean deploy(ServerWorld world, BlockPos pos) {
        var state = world.getBlockState(pos);
        if (!state.isOf(BLOCK)) return false;
        // Start at the package's top, clear of its own collision; it settles as the cube disappears.
        if (!release(world, Vec3d.ofBottomCenter(pos).add(0, .5, 0), state.get(FACING).asRotation(), null)) return false;
        world.removeBlock(pos, false);
        return true;
    }
    /** Shared mob creation for a placed package or a projectile; the caller consumes its own source on success. */
    public static boolean release(ServerWorld world, Vec3d position, float yaw, Entity source) {
        if (world.getDifficulty() == Difficulty.PEACEFUL) return false;
        var mob = EnchantedTrainingSet.DRAKE_TYPE.create(world);
        if (mob == null) return false;
        mob.refreshPositionAndAngles(position.x, position.y, position.z, yaw, 0);
        if (!world.isSpaceEmpty(mob) || !world.getOtherEntities(source, mob.getBoundingBox(), e -> !e.isSpectator()).isEmpty()) return false;
        mob.initialize(world, world.getLocalDifficulty(mob.getBlockPos()), SpawnReason.MOB_SUMMONED, null, null);
        mob.setPersistent();
        if (!world.spawnEntity(mob)) return false;
        world.playSound(null, mob.getBlockPos(), SoundEvents.BLOCK_IRON_TRAPDOOR_OPEN, SoundCategory.BLOCKS, 1, .8f);
        world.emitGameEvent(mob, GameEvent.ENTITY_PLACE, mob.getBlockPos());
        return true;
    }
}
