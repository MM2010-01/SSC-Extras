package sscextras.events.farm;

import java.util.List;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import sscextras.config.FarmWorkConfig;

/** A mature wheat or beetroot plant yields one crop. Carrots and potatoes yield about three after replanting. */
public record FarmProduce(int singleYield, int multiYield) {
    static final FarmProduce EMPTY = new FarmProduce(0, 0);
    private static final int ROOTS_PER_SINGLE = 3;

    static int units(Item item) {
        if (item == Items.WHEAT || item == Items.BEETROOT) return ROOTS_PER_SINGLE;
        return item == Items.CARROT || item == Items.POTATO ? 1 : 0;
    }

    FarmProduce add(Item item, int count) {
        return switch (units(item)) {
            case ROOTS_PER_SINGLE -> new FarmProduce(singleYield + count, multiYield);
            case 1 -> new FarmProduce(singleYield, multiYield + count);
            default -> this;
        };
    }

    public int count() { return singleYield + multiYield; }
    int units() { return singleYield * ROOTS_PER_SINGLE + multiYield; }
    static int unitsPerEmerald() { return FarmWorkConfig.producePerEmerald() * ROOTS_PER_SINGLE; }
    public int credits() { return units() / unitsPerEmerald(); }

    /** Quote exactly what the farmer can take. Any fractional credit stays in the seller's inventory. */
    public static FarmProduce sale(Inventory inventory) {
        var total = EMPTY;
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            total = total.add(stack.getItem(), stack.getCount());
        }
        int soldUnits = total.units() - total.units() % unitsPerEmerald();
        int singles = Math.min(total.singleYield, soldUnits / ROOTS_PER_SINGLE);
        return new FarmProduce(singles, soldUnits - singles * ROOTS_PER_SINGLE);
    }

    /** Transfer the quoted quantities of each yield class to the farmer. */
    void transfer(Inventory inventory, List<ItemStack> stock) {
        int singles = singleYield, multiples = multiYield;
        for (int slot = 0; slot < inventory.size() && (singles > 0 || multiples > 0); slot++) {
            var stack = inventory.getStack(slot);
            int weight = units(stack.getItem());
            int take = Math.min(stack.getCount(), switch (weight) {
                case ROOTS_PER_SINGLE -> singles;
                case 1 -> multiples;
                default -> 0;
            });
            if (take == 0) continue;
            stock.add(inventory.removeStack(slot, take));
            if (weight == ROOTS_PER_SINGLE) singles -= take;
            else multiples -= take;
        }
    }
}
