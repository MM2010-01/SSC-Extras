package sscextras.blocks.pedestal;

import java.util.List;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import sscextras.entities.golem.DrakeGolem;

/** The same eight-part slab, with one saved, server-ticked fitting station at its corner. */
public final class CursedDrakePedestal extends DrakePedestal implements BlockEntityProvider {
    public static final CursedDrakePedestal BLOCK = new CursedDrakePedestal();
    public static final BlockItem ITEM = new BlockItem(BLOCK, new Item.Settings());
    private CursedDrakePedestal() { }
    public static void register() {
        Registry.register(Registries.BLOCK, DrakeGolem.id("cursed_drake_pedestal"), BLOCK);
        Registry.register(Registries.ITEM, DrakeGolem.id("cursed_drake_pedestal"), ITEM);
        CursedPedestalBlockEntity.register();
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(ITEM));
    }
    @Override public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return state.get(PART) == 0 ? new CursedPedestalBlockEntity(pos, state) : null;
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        return !world.isClient && state.get(PART) == 0 && type == CursedPedestalBlockEntity.TYPE
                ? (w, p, s, entity) -> ((CursedPedestalBlockEntity)entity).tick() : null;
    }
    @Override public void onSteppedOn(World world, BlockPos pos, BlockState state, Entity entity) {
        super.onSteppedOn(world, pos, state, entity);
        if (entity instanceof ServerPlayerEntity player && player.isOnGround()
                && Math.abs(player.getY() - pos.getY() - HEIGHT) < .05
                && world.getBlockEntity(corner(pos, state)) instanceof CursedPedestalBlockEntity station) station.capture(player);
    }
    @Override public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState next, boolean moved) {
        if (!state.isOf(next.getBlock()) && world.getBlockEntity(corner(pos, state)) instanceof CursedPedestalBlockEntity station)
            station.release();
        super.onStateReplaced(state, world, pos, next, moved);
    }
    @Override public void appendTooltip(ItemStack stack, BlockView world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable("tooltip.ssc-extras.cursed_drake_pedestal").formatted(Formatting.DARK_PURPLE));
    }
}
