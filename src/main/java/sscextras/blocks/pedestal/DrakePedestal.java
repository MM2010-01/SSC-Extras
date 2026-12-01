package sscextras.blocks.pedestal;

import java.util.List;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.*;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.*;
import sscextras.blocks.PlatformFootprint;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeGolemBody;

/** A low, elongated rune slab. The real Golem and its existing power own rest and reserve. */
public class DrakePedestal extends Block {
    public static final double HEIGHT = .25, RECHARGE_PER_TICK = .025;
    public static final IntProperty PART = IntProperty.of("part", 0, 7);
    public static final DirectionProperty FACING = HorizontalFacingBlock.FACING;
    public static final PlatformFootprint FOOTPRINT = new PlatformFootprint(2, 4, HEIGHT, PART, FACING);
    public static final DrakePedestal BLOCK = new DrakePedestal();
    public static final BlockItem ITEM = new BlockItem(BLOCK, new Item.Settings());
    private static final VoxelShape SHAPE = createCuboidShape(0, 0, 0, 16, 4, 16);

    protected DrakePedestal() {
        super(Settings.create().mapColor(MapColor.STONE_GRAY).strength(3.5f, 9).requiresTool().sounds(BlockSoundGroup.STONE).nonOpaque());
        setDefaultState(getStateManager().getDefaultState().with(PART, 0).with(FACING, Direction.NORTH));
    }
    public static void register() {
        Registry.register(Registries.BLOCK, DrakeGolem.id("drake_pedestal"), BLOCK);
        Registry.register(Registries.ITEM, DrakeGolem.id("drake_pedestal"), ITEM);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(ITEM));
        CursedDrakePedestal.register();
    }
    @Override protected void appendProperties(StateManager.Builder<Block, BlockState> builder) { builder.add(PART, FACING); }
    public static BlockPos corner(BlockPos pos, BlockState state) { return FOOTPRINT.corner(pos, state); }
    public static BlockPos part(BlockPos corner, BlockState state, int part) { return FOOTPRINT.part(corner, state, part); }
    public static boolean isPedestal(BlockState state) { return state.getBlock() instanceof DrakePedestal; }
    public static boolean familiar(PlayerEntity player, BlockPos pos) {
        return isPedestal(player.getWorld().getBlockState(pos)) && DrakeGolem.is(player);
    }
    public static boolean intact(World world, BlockPos corner) {
        var state = world.getBlockState(corner);
        return isPedestal(state) && state.get(PART) == 0 && FOOTPRINT.intact(world, corner, state);
    }
    public static Vec3d position(BlockPos corner, BlockState state) {
        var front = state.get(FACING);
        // The authored tail extends farther behind the player origin than the muzzle extends forward.
        return FOOTPRINT.center(corner, state).add(front.getOffsetX() * .6, 0, front.getOffsetZ() * .6);
    }
    /** Initial structure placement uses the supplied region state before the entity's chunk reaches FULL. */
    public static void positionNewBody(LivingEntity body, BlockPos home, BlockState state) {
        var at = isPedestal(state) ? position(home, state) : Vec3d.ofBottomCenter(home.up());
        float yaw = isPedestal(state) ? state.get(FACING).asRotation() : 0;
        body.refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0);
        body.prevBodyYaw = body.bodyYaw = body.prevHeadYaw = body.headYaw = yaw;
    }
    /** Place a body on a validated pedestal before its fitting hold or rest pose is captured. */
    public static void align(LivingEntity body, Vec3d at, float yaw) {
        body.setPosition(at); body.setVelocity(Vec3d.ZERO); body.setOnGround(true); body.fallDistance = 0;
        body.setYaw(yaw); body.prevYaw = yaw; body.setPitch(0); body.prevPitch = 0;
        body.bodyYaw = body.prevBodyYaw = body.headYaw = body.prevHeadYaw = yaw;
    }
    public static BlockPos beneath(PlayerEntity player) { return beneath((Entity)player); }
    public static BlockPos beneath(LivingEntity body) { return beneath((Entity)body); }
    public static BlockPos beneath(Entity entity) {
        var pos = BlockPos.ofFloored(entity.getX(), entity.getY() - .05, entity.getZ());
        var state = entity.getWorld().getBlockState(pos);
        if (!isPedestal(state)) return null;
        var corner = corner(pos, state);
        return Math.abs(entity.getY() - corner.getY() - HEIGHT) < .05 && intact(entity.getWorld(), corner) ? corner : null;
    }
    public static boolean standing(PlayerEntity player) { return player.isOnGround() && beneath(player) != null; }
    /** Space above the actual slab, independent of the forward-shifted resting origin. */
    public static Box clearance(BlockPos corner, BlockState state) {
        return FOOTPRINT.surface(corner, state, 2).contract(.001);
    }
    /** Validates the whole slab's clearance; never moves a player or changes their power state. */
    public static Vec3d restPosition(LivingEntity player, BlockPos corner) {
        var world = player.getWorld();
        if (!intact(world, corner)) return null;
        var state = world.getBlockState(corner); var position = position(corner, state);
        if (player.squaredDistanceTo(position) > 16) return null;
        var room = clearance(corner, state);
        if (!world.isSpaceEmpty(player, room) || !world.getOtherEntities(player, room,
                entity -> entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator()).isEmpty()) return null;
        return position;
    }
    @Override public BlockState getPlacementState(ItemPlacementContext context) {
        var state = getDefaultState().with(FACING, context.getHorizontalPlayerFacing().getOpposite());
        return FOOTPRINT.canPlace(context, state) ? state : null;
    }
    @Override public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        FOOTPRINT.complete(world, pos, state);
    }
    @Override public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState next, boolean moved) {
        super.onStateReplaced(state, world, pos, next, moved);
        if (!state.isOf(next.getBlock())) FOOTPRINT.removeOthers(world, pos, state);
    }
    @Override public List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) { return List.of(asItem().getDefaultStack()); }
    @Override public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) { return SHAPE; }
    @Override public boolean canPathfindThrough(BlockState state, BlockView world, BlockPos pos, net.minecraft.entity.ai.pathing.NavigationType type) { return false; }
    @Override public BlockState rotate(BlockState state, BlockRotation rotation) { return state.with(FACING, rotation.rotate(state.get(FACING))); }
    @Override public BlockState mirror(BlockState state, BlockMirror mirror) {
        return mirror == BlockMirror.NONE ? state : rotate(state, mirror.getRotation(state.get(FACING))).with(PART, state.get(PART) ^ 1);
    }
    @Override public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (hand != Hand.MAIN_HAND || !DrakeGolem.is(player)
                || player.getStackInHand(hand).getItem() instanceof sscextras.items.golem.DrakeGolemSpawnEgg) return ActionResult.PASS;
        if (world.isClient) return ActionResult.SUCCESS;
        var body = DrakeGolemBody.get(player);
        if (body != null && body.restOnPedestal(corner(pos, state), true)) return ActionResult.CONSUME;
        return ActionResult.FAIL;
    }
    @Override public void appendTooltip(ItemStack stack, BlockView world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable("tooltip.ssc-extras.drake_pedestal").formatted(Formatting.GRAY));
    }
}
