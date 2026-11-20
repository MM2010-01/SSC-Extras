package sscextras.items.inventory;

import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Native chests own deposited stacks. Callers own destinations, cargo and permissions. */
public final class InventoryStorage {
    private InventoryStorage() { }
    /** Native chest obstruction/double-chest rules, or the actual inventory of another loaded container. */
    public static Inventory container(ServerWorld world, BlockPos pos) {
        if (!world.isChunkLoaded(pos)) return null;
        if (world.getBlockState(pos).getBlock() instanceof ChestBlock) return chest(world, pos);
        return world.getBlockEntity(pos) instanceof Inventory inventory ? inventory : null;
    }
    public static Inventory chest(ServerWorld world, BlockPos pos) {
        if (!world.isChunkLoaded(pos)) return null;
        var state = world.getBlockState(pos);
        return world.getBlockEntity(pos) instanceof ChestBlockEntity && state.getBlock() instanceof ChestBlock chest
                ? ChestBlock.getInventory(chest, state, world, pos, false) : null;
    }
    public static boolean space(Inventory inventory, ItemStack stack) {
        return space(inventory, stack, 1);
    }
    /** Tests capacity for a requested quantity without changing any slots. */
    public static boolean space(Inventory inventory, ItemStack stack, int required) {
        if (stack.isEmpty() || required <= 0) return false;
        int maximum = Math.min(inventory.getMaxCountPerStack(), stack.getMaxCount());
        for (int i = 0; i < inventory.size(); i++) {
            if (!inventory.isValid(i, stack)) continue;
            var existing = inventory.getStack(i);
            if (existing.isEmpty()) required -= maximum;
            else if (ItemStack.canCombine(existing, stack)) required -= Math.max(0, maximum - existing.getCount());
            if (required <= 0) return true;
        }
        return false;
    }
    /** Decrements only what was inserted, leaving overflow in the caller's original stack. */
    public static void insert(Inventory inventory, ItemStack stack) {
        int before = stack.getCount();
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < inventory.size() && !stack.isEmpty(); i++) {
            if (!inventory.isValid(i, stack)) continue;
            var existing = inventory.getStack(i);
            int maximum = Math.min(inventory.getMaxCountPerStack(), stack.getMaxCount());
            if (pass == 0 && !existing.isEmpty() && ItemStack.canCombine(existing, stack)) {
                int moved = Math.min(stack.getCount(), Math.max(0, maximum - existing.getCount()));
                existing.increment(moved); stack.decrement(moved);
            } else if (pass == 1 && existing.isEmpty()) inventory.setStack(i, stack.split(Math.min(stack.getCount(), maximum)));
        }
        if (stack.getCount() != before) inventory.markDirty();
    }
}
