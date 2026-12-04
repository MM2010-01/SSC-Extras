package sscextras.items.inventory;

import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;

/** Native serialized containers. Nested ItemStack values are decoded copies. */
public final class NestedItemStacks {
    private NestedItemStacks() { }
    public record Identity(net.minecraft.item.Item item, String key) { }
    public record Found(Identity type, java.util.UUID id) { }

    /** Content discovery only: positions, record validity and despawn protection stay live. */
    public static final class IdentityScanner {
        private final Identity[] types;
        private final java.util.Map<ItemStack, Snapshot> snapshots = new java.util.WeakHashMap<>();
        private record Snapshot(net.minecraft.item.Item item, net.minecraft.nbt.NbtCompound tag, java.util.List<Found> found) { }
        public IdentityScanner(Identity... types) {
            if (types.length > 30) throw new IllegalArgumentException("Too many identity types");
            this.types = types.clone();
        }
        public java.util.List<Found> scan(ItemStack stack) {
            if (stack.isEmpty() || !stack.hasNbt()) return java.util.List.of();
            var tag = stack.getNbt();
            var previous = snapshots.get(stack);
            if (previous != null && previous.item == stack.getItem() && previous.tag.equals(tag)) return previous.found;
            // Ordinary enchanted/named stacks need neither a snapshot nor a result allocation.
            boolean candidate = false;
            for (var type : types) candidate |= stack.isOf(type.item) && tag.containsUuid(type.key);
            var contents = tag.contains("BlockEntityTag") ? tag.getCompound("BlockEntityTag") : tag;
            if (!candidate && (!contents.contains("Items", NbtElement.LIST_TYPE)
                    || contents.getList("Items", NbtElement.COMPOUND_TYPE).isEmpty())) {
                snapshots.remove(stack); return java.util.List.of();
            }
            var found = new java.util.ArrayList<Found>();
            scan(stack.getItem(), tag, 0, (1 << types.length) - 1, found);
            var result = java.util.List.copyOf(found);
            // Bound retained NBT; weak keys also release inventories that leave the world.
            if (snapshots.size() >= 256) snapshots.clear();
            snapshots.put(stack, new Snapshot(stack.getItem(), tag.copy(), result));
            return result;
        }
        private void scan(net.minecraft.item.Item item, net.minecraft.nbt.NbtCompound tag, int depth,
                          int remaining, java.util.List<Found> found) {
            for (int i = 0; i < types.length; i++) if ((remaining & (1 << i)) != 0) {
                var type = types[i];
                if (item == type.item && tag.containsUuid(type.key)) {
                    found.add(new Found(type, tag.getUuid(type.key))); remaining &= ~(1 << i);
                }
            }
            if (remaining == 0 || depth == 16) return;
            var contents = tag.contains("BlockEntityTag") ? tag.getCompound("BlockEntityTag") : tag;
            var items = contents.getList("Items", NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < items.size(); i++) {
                var child = items.getCompound(i);
                if (child.getByte("Count") <= 0 || !child.contains("tag", NbtElement.COMPOUND_TYPE)) continue;
                var id = net.minecraft.util.Identifier.tryParse(child.getString("id"));
                var childItem = id == null ? net.minecraft.item.Items.AIR : net.minecraft.registry.Registries.ITEM.get(id);
                if (childItem != net.minecraft.item.Items.AIR) scan(childItem, child.getCompound("tag"), depth + 1, remaining, found);
            }
        }
    }
    public static void visit(ItemStack stack, Predicate<ItemStack> match, Consumer<ItemStack> callback, int depth) {
        map(stack, match, item -> { callback.accept(item); return item; }, depth);
    }
    /** Return a replacement only for changed stacks. The caller installs the result in the owning slot. */
    public static ItemStack map(ItemStack stack, Predicate<ItemStack> match, UnaryOperator<ItemStack> replace) {
        return map(stack, match, replace, 0);
    }
    private static NbtCompound contents(ItemStack stack) {
        var tag = stack.getNbt();
        return tag.contains("BlockEntityTag") ? tag.getCompound("BlockEntityTag") : tag;
    }
    private static ItemStack map(ItemStack stack, Predicate<ItemStack> match, UnaryOperator<ItemStack> replace, int depth) {
        if (stack.isEmpty() || depth > 16 || !stack.hasNbt()) return stack;
        if (match.test(stack)) return replace.apply(stack);
        if (depth == 16) return stack;
        var items = contents(stack).getList("Items", NbtElement.COMPOUND_TYPE);
        var result = stack;
        for (int i = 0; i < items.size(); i++) {
            var item = items.getCompound(i);
            if (!item.contains("tag", NbtElement.COMPOUND_TYPE)) continue;
            var child = ItemStack.fromNbt(item);
            var updated = map(child, match, replace, depth + 1);
            if (updated == child) continue;
            if (result == stack) result = stack.copy();
            var entry = contents(result).getList("Items", NbtElement.COMPOUND_TYPE).getCompound(i);
            entry.remove("tag");
            entry.remove("ForgeCaps");
            updated.writeNbt(entry);
        }
        return result;
    }
}
