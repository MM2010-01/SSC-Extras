package sscextras.blocks.trashcan;

import java.util.Arrays;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.*;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.screen.*;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

/** Persistent native block inventory. Each complete input stack commits atomically after 20 loaded ticks. */
public final class TrashcanEntity extends BlockEntity implements SidedInventory, NamedScreenHandlerFactory {
    private final DefaultedList<ItemStack> stacks = DefaultedList.ofSize(18, ItemStack.EMPTY);
    private final ItemStack[] batches = new ItemStack[9];
    private final int[] progress = new int[9];
    public TrashcanEntity(BlockPos pos, BlockState state) { super(Trashcan.ENTITY, pos, state); Arrays.fill(batches, ItemStack.EMPTY); }
    public static void tick(World world, BlockPos pos, BlockState state, TrashcanEntity self) {
        for (int slot = 0; slot < 9; slot++) {
            var input = self.getStack(slot);
            if (input.isEmpty() || !Trashcan.accepts(input)) { self.progress[slot] = 0; self.batches[slot] = ItemStack.EMPTY; continue; }
            if (!ItemStack.areEqual(input, self.batches[slot])) { self.batches[slot] = input.copy(); self.progress[slot] = 0; }
            if (self.progress[slot] < 20) { self.progress[slot]++; self.markDirty(); }
            if (self.progress[slot] == 20) self.convert(slot);
        }
    }
    private boolean convert(int slot) {
        var input = getStack(slot);
        long amount = (long)input.getCount() * Trashcan.yield(world, input);
        if (amount > 9 * 64) return false;
        var proposed = new SimpleInventory(9);
        for (int i = 0; i < 9; i++) proposed.setStack(i, getStack(i + 9).copy());
        // Native inventory insertion splits across output slots; never overstack or consume partially.
        long remaining = amount;
        while (remaining > 0) {
            int count = (int)Math.min(64, remaining);
            if (!proposed.addStack(new ItemStack(Trashcan.output(input), count)).isEmpty()) return false;
            remaining -= count;
        }
        for (int i = 0; i < 9; i++) stacks.set(i + 9, proposed.getStack(i));
        stacks.set(slot, ItemStack.EMPTY); batches[slot] = ItemStack.EMPTY; progress[slot] = 0;
        markDirty(); return true;
    }
    @Override public int size() { return stacks.size(); }
    @Override public boolean isEmpty() { return stacks.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getStack(int slot) { return stacks.get(slot); }
    @Override public ItemStack removeStack(int slot, int count) { var result = Inventories.splitStack(stacks, slot, count); if (!result.isEmpty()) markDirty(); return result; }
    @Override public ItemStack removeStack(int slot) { var result = Inventories.removeStack(stacks, slot); markDirty(); return result; }
    @Override public void setStack(int slot, ItemStack stack) { stacks.set(slot, stack); stack.setCount(Math.min(stack.getCount(), Math.min(getMaxCountPerStack(), stack.getMaxCount()))); markDirty(); }
    @Override public void clear() { stacks.clear(); Arrays.fill(progress, 0); Arrays.fill(batches, ItemStack.EMPTY); markDirty(); }
    @Override public boolean canPlayerUse(PlayerEntity player) { return world != null && world.getBlockEntity(pos) == this && player.squaredDistanceTo(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 64; }
    @Override public boolean isValid(int slot, ItemStack stack) { return slot < 9 && Trashcan.accepts(stack); }
    @Override public int[] getAvailableSlots(Direction side) { return side == Direction.UP ? new int[]{0,1,2,3,4,5,6,7,8} : new int[]{9,10,11,12,13,14,15,16,17}; }
    @Override public boolean canInsert(int slot, ItemStack stack, Direction side) { return isValid(slot, stack); }
    @Override public boolean canExtract(int slot, ItemStack stack, Direction side) { return slot >= 9; }
    @Override public Text getDisplayName() { return Text.translatable("block.ssc-extras.trashcan"); }
    @Override public ScreenHandler createMenu(int syncId, PlayerInventory inventory, PlayerEntity player) { return new TrashcanScreenHandler(syncId, inventory, this); }
    @Override protected void writeNbt(NbtCompound nbt) { super.writeNbt(nbt); Inventories.writeNbt(nbt, stacks); nbt.putIntArray("Progress", progress); }
    @Override public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt); stacks.clear(); Inventories.readNbt(nbt, stacks);
        int[] saved = nbt.getIntArray("Progress");
        for (int i = 0; i < 9; i++) { progress[i] = i < saved.length ? MathHelper.clamp(saved[i], 0, 20) : 0; batches[i] = getStack(i).copy(); }
    }
}
