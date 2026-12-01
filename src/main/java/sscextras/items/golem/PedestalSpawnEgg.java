package sscextras.items.golem;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.dispenser.ItemDispenserBehavior;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;
import sscextras.blocks.PlatformFootprint;

/** Places one golem and its pedestal together, using the block's native orientation and support checks. */
public abstract class PedestalSpawnEgg extends SpawnEggItem {
    private final EntityType<? extends MobEntity> type;
    private final Block pedestal;
    private final PlatformFootprint footprint;
    private final String spaceHint;

    protected PedestalSpawnEgg(EntityType<? extends MobEntity> type, int base, int spots, Block pedestal,
                               PlatformFootprint footprint, String spaceHint) {
        super(type, base, spots, new Item.Settings());
        this.type = type;
        this.pedestal = pedestal;
        this.footprint = footprint;
        this.spaceHint = spaceHint;
    }

    protected final void register(Identifier id) {
        Registry.register(Registries.ITEM, id, this);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> entries.add(this));
        DispenserBlock.registerBehavior(this, new ItemDispenserBehavior() {
            @Override protected ItemStack dispenseSilently(BlockPointer pointer, ItemStack stack) {
                var facing = pointer.getBlockState().get(DispenserBlock.FACING);
                var at = pointer.getPos().offset(facing);
                if (place(new AutomaticItemPlacementContext(pointer.getWorld(), at, facing, stack, Direction.UP), at))
                    stack.decrement(1);
                return stack;
            }
        });
    }

    @Override public ActionResult useOnBlock(ItemUsageContext usage) {
        if (usage.getWorld().isClient) return ActionResult.SUCCESS;
        if (!place(new ItemPlacementContext(usage), usage.getBlockPos())) {
            if (usage.getPlayer() != null) usage.getPlayer().sendMessage(Text.translatable(spaceHint), true);
            return ActionResult.FAIL;
        }
        if (usage.getPlayer() == null || !usage.getPlayer().getAbilities().creativeMode) usage.getStack().decrement(1);
        return ActionResult.CONSUME;
    }

    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        return TypedActionResult.pass(player.getStackInHand(hand));
    }

    protected abstract MobEntity spawn(ServerWorld world, BlockPos corner, BlockState state, float playerYaw);

    private boolean place(ItemPlacementContext context, BlockPos clicked) {
        if (!(context.getWorld() instanceof ServerWorld world)) return false;
        var clickedState = world.getBlockState(clicked);
        boolean existing = clickedState.isOf(pedestal);
        var corner = existing ? footprint.corner(clicked, clickedState) : context.getBlockPos();
        var state = existing ? world.getBlockState(corner) : pedestal.getPlacementState(context);
        if (state == null || !state.isOf(pedestal) || existing && !footprint.intact(world, corner, clickedState)) return false;
        var player = context.getPlayer();
        BlockState[] previous = existing ? null : new BlockState[footprint.size()];
        for (int i = 0; i < footprint.size(); i++) {
            var at = footprint.part(corner, state, i);
            if (!world.isInBuildLimit(at) || !world.getWorldBorder().contains(at) || player != null
                    && (!world.canPlayerModifyAt(player, at) || !player.canPlaceOn(at, context.getSide(), context.getStack()))) return false;
            if (!existing) {
                if (!world.getFluidState(at).isEmpty()) return false;
                previous[i] = world.getBlockState(at);
            }
        }
        if (!existing) {
            if (!world.isSpaceEmpty(type.getDimensions().getBoxAt(footprint.center(corner, state)))
                    || !world.setBlockState(corner, state, Block.NOTIFY_ALL)) return false;
            pedestal.onPlaced(world, corner, state, player, pedestal.asItem().getDefaultStack());
        }
        var body = spawn(world, corner, state, context.getPlayerYaw());
        if (body == null) {
            if (!existing) for (int i = 0; i < previous.length; i++)
                world.setBlockState(footprint.part(corner, state, i), previous[i], Block.NOTIFY_ALL);
            return false;
        }
        if (context.getStack().hasCustomName()) body.setCustomName(context.getStack().getName());
        world.emitGameEvent(player, GameEvent.ENTITY_PLACE, corner);
        return true;
    }
}
