package sscextras.entities.cart;

import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.GameRules;
import net.minecraft.world.WorldEvents;
import net.minecraft.world.event.GameEvent;
import sscextras.items.inventory.InventoryStorage;
import sscextras.events.farm.FarmLabor;

/** Shared crop readiness and server-only crop transactions. InventoryStorage owns stack merging and overflow. */
public final class CartFarming {
    @FunctionalInterface
    public interface HarvestListener {
        void harvested(CartEntity cart, BlockPos crop, List<ItemStack> gained);
    }
    /** Only committed crop output, net of the seed used for replanting. List/stacks are read-only to listeners. */
    public static final Event<HarvestListener> HARVEST = EventFactory.createArrayBacked(HarvestListener.class,
            listeners -> (cart, pos, gained) -> { for (var listener : listeners) listener.harvested(cart, pos, gained); });
    private record Operation(CartEntity cart, BlockPos crop) { }
    private static final ThreadLocal<Operation> OPERATION = new ThreadLocal<>();
    private CartFarming() { }
    /** Identifies the mechanical action inside native crop callbacks; this does not bypass any permissions. */
    public static CartEntity activeCart(PlayerEntity actor, BlockPos crop) {
        var operation = OPERATION.get();
        return operation != null && operation.crop.equals(crop) && operation.cart.farmingPlayer() == actor ? operation.cart : null;
    }
    public static boolean seed(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem item && item.getBlock() instanceof CropBlock;
    }
    public static CropBlock ripeCrop(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMature(state) ? crop : null;
    }
    public static boolean work(CartEntity cart,Vec3d from,Vec3d to) {
        if (!(cart.getWorld() instanceof ServerWorld world) || cart.hauler()==null || cart.handLed()) return false;
        var kind=cart.kind();if(!kind.harvests() && !kind.plants())return false;
        double distance=to.subtract(from).horizontalLength();
        if(distance<.001 || distance>4) return false;
        int steps=Math.max(1,(int)Math.ceil(distance*2));boolean changed=false;
        var forward=cart.forward();var side=new Vec3d(forward.z,0,-forward.x);
        Set<BlockPos> visited=new HashSet<>();
        for(int step=1;step<=steps;step++) {
            var center=from.lerp(to,step/(double)steps);
            for(int row=-1;row<=1;row++) {
                var sample=center.add(side.multiply(row)).add(forward.multiply(kind.harvests()?.44:-.7));
                var soil=BlockPos.ofFloored(sample.x,sample.y-.08,sample.z);
                if(visited.add(soil))changed|=cell(cart,world,soil);
            }
        }
        return changed;
    }
    public static boolean cell(CartEntity cart,ServerWorld world,BlockPos soil) {
        var previous = OPERATION.get(); OPERATION.set(new Operation(cart, soil.up()));
        try { return workCell(cart, world, soil); }
        finally { if (previous == null) OPERATION.remove(); else OPERATION.set(previous); }
    }
    private static boolean workCell(CartEntity cart,ServerWorld world,BlockPos soil) {
        if (!world.isChunkLoaded(soil) || !(world.getBlockState(soil).getBlock() instanceof FarmlandBlock)) return false;
        var pos=soil.up();var state=world.getBlockState(pos);var actor=cart.farmingPlayer();
        if(actor!=null ? !actor.canModifyBlocks() || !world.canPlayerModifyAt(actor,pos)
                : !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) return false;
        var crop = ripeCrop(state);
        if(cart.kind().harvests() && crop != null) {
            if(actor!=null && !PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(world,actor,pos,state,world.getBlockEntity(pos))) return false;
            var drops=Block.getDroppedStacks(state,world,pos,world.getBlockEntity(pos),cart.hauler(),ItemStack.EMPTY);
            var next=copy(cart);BlockState replacement=Blocks.AIR.getDefaultState();
            boolean cargoSeed = false;
            if(cart.kind().plants()) {
                // Reserve from cargo or this crop's own drops before testing output space.
                cargoSeed = takeSeed(next,crop);
                if(!cargoSeed && !takeSeed(drops,crop))return false;
                replacement=crop.getDefaultState();
                if(!replacement.canPlaceAt(world,pos))return false;
            }
            var gained = new ArrayList<ItemStack>();
            for(var drop:drops) if(!drop.isEmpty()) gained.add(drop.copy());
            if(cargoSeed) takeSeed(gained,crop);
            gained.removeIf(ItemStack::isEmpty);
            for(var drop:drops) { InventoryStorage.insert(next,drop);if(!drop.isEmpty())return false; }
            if(!world.setBlockState(pos,replacement,Block.NOTIFY_ALL))return false;
            commit(cart,next);
            world.syncWorldEvent(WorldEvents.BLOCK_BROKEN,pos,Block.getRawIdFromState(state));
            world.emitGameEvent(cart.hauler(),GameEvent.BLOCK_DESTROY,pos);
            state.onStacksDropped(world,pos,ItemStack.EMPTY,true);
            if(actor!=null)PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(world,actor,pos,state,null);
            HARVEST.invoker().harvested(cart,pos,List.copyOf(gained));
            return true;
        }
        if(!cart.kind().plants() || !state.isAir())return false;
        var assignedSeed = FarmLabor.plantingSeed(cart);
        for(int i=0;i<cart.size();i++) {
            var stack=cart.getStack(i);if(!seed(stack) || assignedSeed != null && !stack.isOf(assignedSeed))continue;
            var plant=((BlockItem)stack.getItem()).getBlock().getDefaultState();
            if(!plant.canPlaceAt(world,pos) || actor!=null && !actor.canPlaceOn(soil,Direction.UP,stack))continue;
            if(world.setBlockState(pos,plant,Block.NOTIFY_ALL)) {
                cart.removeStack(i,1);world.emitGameEvent(cart.hauler(),GameEvent.BLOCK_PLACE,pos);return true;
            }
        }
        return false;
    }
    private static SimpleInventory copy(CartEntity cart) {
        var copy=new SimpleInventory(cart.size());for(int i=0;i<cart.size();i++)copy.setStack(i,cart.getStack(i).copy());return copy;
    }
    private static void commit(CartEntity cart,SimpleInventory next) {
        for(int i=0;i<cart.size();i++)cart.setStack(i,next.getStack(i));
    }
    private static boolean matches(ItemStack stack,CropBlock crop) {
        return seed(stack) && ((BlockItem)stack.getItem()).getBlock()==crop;
    }
    private static boolean takeSeed(SimpleInventory inventory,CropBlock crop) {
        for(int i=0;i<inventory.size();i++)if(matches(inventory.getStack(i),crop)){inventory.removeStack(i,1);return true;}return false;
    }
    private static boolean takeSeed(List<ItemStack> drops,CropBlock crop) {
        for(var stack:drops)if(matches(stack,crop)){stack.decrement(1);return true;}return false;
    }
}
