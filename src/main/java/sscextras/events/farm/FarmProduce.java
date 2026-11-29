package sscextras.events.farm;

import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import sscextras.config.FarmWorkConfig;

/** All eligible crops earn the same rate. Sell wheat and beetroot first to leave planting stock in mixed cargo. */
public record FarmProduce(int singleYield, int multiYield) {
    static final FarmProduce EMPTY = new FarmProduce(0, 0);
    // The labor account stores partial wages in thirds of a crop.
    private static final int UNITS_PER_CROP = 3;

    private static boolean plantingStock(Item item) {
        return item == Items.CARROT || item == Items.POTATO;
    }

    static int units(Item item) {
        return item == Items.WHEAT || item == Items.BEETROOT || plantingStock(item) ? UNITS_PER_CROP : 0;
    }

    FarmProduce add(Item item, int count) {
        if (units(item) == 0) return this;
        return plantingStock(item) ? new FarmProduce(singleYield, multiYield + count)
                : new FarmProduce(singleYield + count, multiYield);
    }

    public int count() { return singleYield + multiYield; }
    int units() { return count() * UNITS_PER_CROP; }
    static int unitsPerEmerald() { return FarmWorkConfig.producePerEmerald() * UNITS_PER_CROP; }
    public int credits() { return units() / unitsPerEmerald(); }

    /** Quote one complete physical batch. */
    public static FarmProduce sale(Inventory inventory) {
        return sale(List.of(inventory));
    }

    static FarmProduce sale(List<Inventory> inventories) {
        var total = EMPTY;
        for (var inventory : inventories) {
            for (int slot = 0; slot < inventory.size(); slot++) {
                var stack = inventory.getStack(slot);
                total = total.add(stack.getItem(), stack.getCount());
            }
        }
        int needed = FarmWorkConfig.producePerEmerald();
        if (total.count() < needed) return EMPTY;
        int singles = Math.min(total.singleYield, needed);
        return new FarmProduce(singles, needed - singles);
    }

    /** Take each quoted crop once and pass its actual source and stack to the receiving farmer. */
    void transfer(List<Inventory> inventories, BiConsumer<Inventory, ItemStack> receive) {
        int singles = singleYield, multiples = multiYield;
        for (var inventory : inventories) {
            int remaining = singles + multiples;
            if (remaining == 0) break;
            for (int slot = 0; slot < inventory.size() && (singles > 0 || multiples > 0); slot++) {
                var stack = inventory.getStack(slot);
                if (units(stack.getItem()) == 0) continue;
                boolean roots = plantingStock(stack.getItem());
                int take = Math.min(stack.getCount(), roots ? multiples : singles);
                if (take == 0) continue;
                var moved = inventory.removeStack(slot, take);
                if (roots) multiples -= moved.getCount();
                else singles -= moved.getCount();
                receive.accept(inventory, moved);
            }
            if (singles + multiples < remaining) inventory.markDirty();
        }
    }
}
