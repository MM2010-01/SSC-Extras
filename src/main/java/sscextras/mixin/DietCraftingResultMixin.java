package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.screen.slot.CraftingResultSlot;
import net.minecraft.screen.slot.Slot;
import org.spongepowered.asm.mixin.Mixin;
import sscextras.items.diet.ConditionerItem;

/** Recheck live permissions before native pickup, shift-click, swap or throw can consume a recipe. */
@Mixin(CraftingResultSlot.class)
public abstract class DietCraftingResultMixin extends Slot {
    protected DietCraftingResultMixin(Inventory inventory, int index, int x, int y) { super(inventory, index, x, y); }
    @Override public boolean canTakeItems(PlayerEntity player) {
        return super.canTakeItems(player) && ConditionerItem.allowCraft(player, getStack());
    }
}
