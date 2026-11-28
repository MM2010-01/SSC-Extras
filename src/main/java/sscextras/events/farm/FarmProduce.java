package sscextras.events.farm;

import java.util.List;
import java.util.function.BiConsumer;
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
    public int credits() { return credits(0); }
    int credits(int remainder) { return (int)(((long)units() + remainder) / unitsPerEmerald()); }

    /** Quote an ordinary basket with no previous cart delivery. */
    public static FarmProduce sale(Inventory inventory) {
        return sale(List.of(inventory), 0);
    }

    /** Price the inventories together, using any fractional wage already earned at the bay. */
    static FarmProduce sale(List<Inventory> inventories, int remainder) {
        var total = EMPTY;
        for (var inventory : inventories) {
            for (int slot = 0; slot < inventory.size(); slot++) {
                var stack = inventory.getStack(slot);
                total = total.add(stack.getItem(), stack.getCount());
            }
        }
        int rate = unitsPerEmerald();
        int fraction = remainder % rate;
        int bundles = (total.units() + fraction) / rate;
        if (bundles == 0) return EMPTY;
        int soldUnits = bundles * rate - fraction;
        int singles = Math.min(total.singleYield, soldUnits / ROOTS_PER_SINGLE);
        int roots = soldUnits - singles * ROOTS_PER_SINGLE;
        // If a single crop is the smallest available change, its spare units stay in wages.
        return roots <= total.multiYield ? new FarmProduce(singles, roots) : new FarmProduce(singles + 1, 0);
    }

    /** Take each quoted crop once and pass its actual source and stack to the receiving farmer. */
    void transfer(List<Inventory> inventories, BiConsumer<Inventory, ItemStack> receive) {
        int singles = singleYield, multiples = multiYield;
        for (var inventory : inventories) {
            int remaining = singles + multiples;
            if (remaining == 0) break;
            for (int slot = 0; slot < inventory.size() && (singles > 0 || multiples > 0); slot++) {
                var stack = inventory.getStack(slot);
                int weight = units(stack.getItem());
                int take = Math.min(stack.getCount(), switch (weight) {
                    case ROOTS_PER_SINGLE -> singles;
                    case 1 -> multiples;
                    default -> 0;
                });
                if (take == 0) continue;
                var moved = inventory.removeStack(slot, take);
                if (weight == ROOTS_PER_SINGLE) singles -= moved.getCount();
                else multiples -= moved.getCount();
                receive.accept(inventory, moved);
            }
            if (singles + multiples < remaining) inventory.markDirty();
        }
    }
}
