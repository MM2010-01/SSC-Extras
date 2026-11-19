package sscextras.blocks.trashcan;

import net.minecraft.entity.player.*;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;

/** Two 3x3 grids backed by the same block inventory for every viewer. */
public final class TrashcanScreenHandler extends ScreenHandler {
    private final Inventory inventory;
    public TrashcanScreenHandler(int syncId, PlayerInventory player) { this(syncId, player, new SimpleInventory(18)); }
    public TrashcanScreenHandler(int syncId, PlayerInventory player, Inventory inventory) {
        super(Trashcan.SCREEN, syncId); checkSize(inventory, 18); this.inventory = inventory; inventory.onOpen(player.player);
        for (int i = 0; i < 18; i++) {
            int index = i;
            addSlot(new Slot(inventory, i, (i < 9 ? 16 : 106) + i % 3 * 18, 29 + (i % 9) / 3 * 18) {
                @Override public boolean canInsert(ItemStack stack) { return index < 9 && Trashcan.accepts(stack); }
            });
        }
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) addSlot(new Slot(player, 9 + row * 9 + col, 8 + col * 18, 105 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(player, col, 8 + col * 18, 163));
    }
    @Override public boolean canUse(PlayerEntity player) { return inventory.canPlayerUse(player); }
    @Override public void onClosed(PlayerEntity player) { super.onClosed(player); inventory.onClose(player); }
    @Override public ItemStack quickMove(PlayerEntity player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = slots.get(index); if (!slot.hasStack()) return ItemStack.EMPTY;
        var stack = slot.getStack(); var original = stack.copy();
        if (index < 18 ? !insertItem(stack, 18, slots.size(), true) : !Trashcan.accepts(stack) || !insertItem(stack, 0, 9, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setStack(ItemStack.EMPTY); else slot.markDirty();
        slot.onTakeItem(player, stack); return original;
    }
}
