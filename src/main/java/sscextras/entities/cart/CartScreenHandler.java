package sscextras.entities.cart;

import net.minecraft.entity.player.*;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.screen.*;
import net.minecraft.screen.slot.Slot;

/** Stable slot IDs across pages; native sync keeps simultaneous viewers on one inventory. */
public final class CartScreenHandler extends ScreenHandler {
    private final Inventory inventory;
    private final Property pageSize=Property.create();
    private final Property page=Property.create();
    public CartScreenHandler(int syncId,PlayerInventory player,PacketByteBuf buf) {
        this(syncId,player,new SimpleInventory(readSize(buf)));
    }
    private static int readSize(PacketByteBuf buf) {
        int size=buf.readVarInt();
        if (size!=27 && size!=54 && size!=81 && size!=135) throw new IllegalArgumentException("Invalid cart inventory size");
        return size;
    }
    public CartScreenHandler(int syncId,PlayerInventory player,Inventory inventory) {
        super(Carts.SCREEN,syncId);this.inventory=inventory;
        pageSize.set(inventory.size());addProperty(pageSize);addProperty(page);inventory.onOpen(player.player);
        for (int i=0;i<inventory.size();i++) {
            final int index=i;
            addSlot(new Slot(inventory,i,8+i%9*18,18+i/9*18) {
                @Override public boolean isEnabled() { return index/pageSize()==page(); }
                @Override public boolean canInsert(ItemStack stack) { return isEnabled() && inventory.isValid(index,stack); }
                @Override public boolean canTakeItems(PlayerEntity player) { return isEnabled(); }
            });
        }
        for (int row=0;row<3;row++) for(int col=0;col<9;col++) addSlot(new Slot(player,9+row*9+col,8+col*18,145+row*18));
        for(int col=0;col<9;col++) addSlot(new Slot(player,col,8+col*18,203));
    }
    public int size() { return inventory.size(); }
    public int pageSize() { return pageSize.get(); }
    public int page() { return Math.min(page.get(),pages()-1); }
    public int pages() { return (size()+pageSize()-1)/pageSize(); }
    /** Native button IDs are signed bytes on the wire; 0/1 navigate, 2..137 resize. */
    public static int layoutButton(int capacity) { return (byte)(capacity+2); }
    @Override public boolean canUse(PlayerEntity player) { return inventory.canPlayerUse(player); }
    @Override public boolean onButtonClick(PlayerEntity player,int id) {
        if (!canUse(player)) return false;
        int capacity=(id&255)-2;
        if(capacity>=9 && capacity<=size()) {
            endQuickCraft();page.set(0);pageSize.set(capacity);sendContentUpdates();return true;
        }
        if(id!=0 && id!=1)return false;
        int next=page()+(id==0?-1:1);
        if(next<0 || next>=pages()) return false;
        endQuickCraft();page.set(next);sendContentUpdates();return true;
    }
    @Override public void onClosed(PlayerEntity player) { super.onClosed(player);inventory.onClose(player); }
    @Override public ItemStack quickMove(PlayerEntity player,int index) {
        if(index<0 || index>=slots.size()) return ItemStack.EMPTY;
        var slot=slots.get(index);if(!slot.isEnabled() || !slot.hasStack()) return ItemStack.EMPTY;
        var stack=slot.getStack();var before=stack.copy();
        int first=page()*pageSize(),last=Math.min(first+pageSize(),inventory.size());
        if(index<inventory.size() ? !insertItem(stack,inventory.size(),slots.size(),true)
                : !insertItem(stack,first,last,false)) return ItemStack.EMPTY;
        if(stack.isEmpty())slot.setStack(ItemStack.EMPTY);else slot.markDirty();
        slot.onTakeItem(player,stack);return before;
    }
}
