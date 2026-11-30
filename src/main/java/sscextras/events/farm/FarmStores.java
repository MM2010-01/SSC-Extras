package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.blocks.trashcan.TrashcanEntity;
import sscextras.entities.cart.*;
import sscextras.items.inventory.InventoryStorage;
import sscextras.events.VillagerWork;
import sscextras.structures.farm.FarmSite;
import sscextras.structures.farm.FarmFields;

/** Real barn inventories and one-shot farm equipment. No recurring crop, seed or cart replenishment. */
public final class FarmStores {
    public static final int SEED_RESERVE = 64;
    private static final List<Item> SEEDS = List.of(Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.CARROT, Items.POTATO);
    private static final List<BlockPos> BINS = List.of(new BlockPos(35,3,40), new BlockPos(36,3,40), new BlockPos(37,3,40),
            new BlockPos(32,3,43), new BlockPos(33,3,43), new BlockPos(32,3,34), new BlockPos(34,3,34), new BlockPos(36,3,34),
            new BlockPos(114,3,43), new BlockPos(115,3,43));
    public static final BlockPos STALL_TRASHCAN = new BlockPos(38,3,40);
    private static final List<BlockPos> TRASHCANS = List.of(STALL_TRASHCAN, new BlockPos(188,3,36), new BlockPos(167,3,28));
    public record Stop(BlockPos container, Vec3d stand) { }
    private FarmStores() { }
    public static String cartTag(FarmSite farm) { return "ssc_extras_farm_cart_" + farm.origin().asLong(); }
    /** Older farms receive equipment once too. Saved bits never reset when a cart is destroyed or moved. */
    public static void provision(ServerWorld world, FarmSite farm) {
        var state = FarmConversionState.get(world.getServer()); var key = GlobalPos.create(world.getRegistryKey(), farm.origin());
        int flags = state.farmCarts.getOrDefault(key, 0);
        for (int slot = 0; slot < 7; slot++) {
            if ((flags & 1 << slot) != 0) continue;
            var park = FarmFields.cartPark(world, farm, slot); if (!world.isChunkLoaded(park)) continue;
            String slotTag = cartTag(farm) + "_" + slot;
            if (!world.getEntitiesByClass(CartEntity.class, new Box(park).expand(8), c -> c.getCommandTags().contains(slotTag)).isEmpty()) {
                flags |= 1 << slot; continue;
            }
            var at = FarmFields.cartPosition(world, farm, slot);
            var footprint = new Box(at.x - 1.4, at.y, at.z - 2.1, at.x + 1.4, at.y + 2.1, at.z + 4.3);
            if (!world.isSpaceEmpty(footprint) || !world.getOtherEntities(null, footprint, e -> e.isAlive()).isEmpty()
                    || !world.getBlockState(park.down()).isSideSolidFullSquare(world, park.down(), Direction.UP)) continue;
            var cart = new CartEntity(Carts.TYPES.get(CartKind.HARVESTER_SEEDER), world, CartKind.HARVESTER_SEEDER);
            cart.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0); cart.addCommandTag(cartTag(farm)); cart.addCommandTag(slotTag);
            cart.setStack(0, new ItemStack(FarmFields.FIELDS.get(slot % FarmFields.FIELDS.size()).seed(), SEED_RESERVE));
            if (world.spawnEntity(cart)) flags |= 1 << slot;
        }
        if (flags != state.farmCarts.getOrDefault(key, 0)) { state.farmCarts.put(key, flags); state.markDirty(); }
    }
    public static List<CartEntity> carts(ServerWorld world, FarmSite farm) {
        return world.getEntitiesByClass(CartEntity.class, farm.area(), cart -> cart.isAlive() && cart.kind() == CartKind.HARVESTER_SEEDER
                && (cart.getCommandTags().contains(cartTag(farm)) || FarmFields.stable(farm, cart.getPos())));
    }
    /** Retain actual planting stock, transfer the remainder once, and credit only recorded mechanical output. */
    public static FarmProduce collect(VillagerEntity farmer, CartEntity cart, FarmLaborData work) {
        return collect(farmer, cart, work, false);
    }
    static boolean needsUnload(CartEntity cart, FarmLaborData work) {
        return !work.harvest.isEmpty() || cart.count(Items.POISONOUS_POTATO) > 0;
    }
    static void collectWaste(VillagerEntity farmer, CartEntity cart) {
        if (farmer.squaredDistanceTo(cart) > 36) return;
        var cargo = FarmStorage.data(farmer).harvest;
        for (int slot = 0; slot < cart.size(); slot++)
            if (cart.getStack(slot).isOf(Items.POISONOUS_POTATO)) cargo.add(cart.removeStack(slot));
    }
    static FarmProduce collect(VillagerEntity farmer, CartEntity cart, FarmLaborData work, boolean manual) {
        if (farmer.squaredDistanceTo(cart) > 36 || !FarmFields.stable(work.binding.farm(), cart.getPos())) return FarmProduce.EMPTY;
        collectWaste(farmer, cart);
        var kept = new HashMap<Item, Integer>(); var credited = FarmProduce.EMPTY;
        int wheatReserve = work.starterSeedsGiven ? FarmFields.field((ServerWorld)cart.getWorld(), work.binding.farm(), 0).plantingSpaces() : SEED_RESERVE;
        for (int slot = 0; slot < cart.size(); slot++) {
            var stack = cart.getStack(slot); if (stack.isEmpty()) continue;
            if (!SEEDS.contains(stack.getItem()) && FarmProduce.units(stack.getItem()) == 0) continue;
            int limit = stack.isOf(Items.WHEAT_SEEDS) ? wheatReserve : SEED_RESERVE;
            int reserve = SEEDS.contains(stack.getItem()) ? Math.min(stack.getCount(), Math.max(0, limit - kept.getOrDefault(stack.getItem(), 0))) : 0;
            kept.merge(stack.getItem(), reserve, Integer::sum);
            int take = stack.getCount() - reserve;
            // Manual workers can sell their other produce directly in the shop.
            if (manual && FarmProduce.units(stack.getItem()) > 0)
                take = Math.min(take, work.harvest.getOrDefault(Registries.ITEM.getId(stack.getItem()), 0));
            if (take == 0) continue;
            var moved = cart.removeStack(slot, take);
            int sold = work.takeHarvest(moved);
            credited = credited.add(moved.getItem(), sold);
            moved.decrement(sold);
            if (!moved.isEmpty()) FarmStorage.data(farmer).harvest.add(moved);
        }
        depositHarvest(farmer, work.binding.farm());
        cart.markDirty(); farmer.swingHand(Hand.MAIN_HAND); return credited;
    }
    private static List<BlockPos> bins(VillagerEntity farmer, FarmSite farm) {
        return BINS.stream().map(farm::at)
                .sorted(Comparator.comparingDouble(pos -> farmer.squaredDistanceTo(Vec3d.ofCenter(pos)))).toList();
    }
    /** Settle the hand-in where the farmer receives it. Any overflow remains in the resident's saved cargo. */
    public static void depositHarvest(VillagerEntity farmer, FarmSite farm) {
        var resident = FarmStorage.data(farmer);
        var cargo = resident.harvest;
        if (cargo.isEmpty() || !farm.equals(resident.farm) || !farm.contains(farmer.getBlockPos())) return;
        var world = (ServerWorld)farmer.getWorld();
        for (var pos : bins(farmer, farm)) {
            var inventory = InventoryStorage.container(world, pos);
            if (inventory == null || inventory instanceof TrashcanEntity) continue;
            deposit(cargo, inventory);
            if (cargo.isEmpty()) return;
        }
    }
    private static boolean acceptsHarvest(Inventory inventory, ItemStack stack) {
        return (inventory instanceof TrashcanEntity) == stack.isOf(Items.POISONOUS_POTATO);
    }
    private static void deposit(List<ItemStack> cargo, Inventory inventory) {
        for (var stack : cargo) if (acceptsHarvest(inventory, stack)) InventoryStorage.insert(inventory, stack);
        cargo.removeIf(ItemStack::isEmpty);
    }
    public static Stop destination(VillagerEntity farmer, FarmSite farm) {
        return find(farmer, farm, inventory -> FarmStorage.data(farmer).harvest.stream()
                .anyMatch(stack -> acceptsHarvest(inventory, stack) && InventoryStorage.space(inventory, stack)));
    }
    static boolean carryingWaste(VillagerEntity farmer) {
        return FarmStorage.data(farmer).harvest.stream().anyMatch(stack -> stack.isOf(Items.POISONOUS_POTATO));
    }
    /** Idle farmers keep the actual stacks until they can reach a trashcan with input space. */
    static Vec3d takeWasteToTrashcan(VillagerEntity farmer, FarmSite farm) {
        if (!carryingWaste(farmer)) return null;
        var cargo = FarmStorage.data(farmer).harvest;
        for (var pos : TRASHCANS.stream().map(farm::at).sorted(Comparator.comparingDouble(p -> farmer.squaredDistanceTo(Vec3d.ofCenter(p)))).toList()) {
            if (!(InventoryStorage.container((ServerWorld)farmer.getWorld(), pos) instanceof TrashcanEntity can)
                    || cargo.stream().noneMatch(stack -> acceptsHarvest(can, stack) && InventoryStorage.space(can, stack))) continue;
            var center = Vec3d.ofCenter(pos);
            // Native idle navigation can stop 1.2 blocks short of the adjacent standing position.
            if (farmer.squaredDistanceTo(center) <= 2.5 * 2.5) {
                farmer.getLookControl().lookAt(center);
                deposit(cargo, can);
                farmer.swingHand(Hand.MAIN_HAND);
                return null;
            }
            var stand = FarmStorage.approach(farmer, pos);
            if (stand != null) return stand;
        }
        return null;
    }
    public static boolean deposit(VillagerEntity farmer, Stop stop) {
        if (farmer.squaredDistanceTo(stop.stand) > 4) return false;
        var inventory = InventoryStorage.container((ServerWorld)farmer.getWorld(), stop.container);
        if (inventory == null) return false;
        var cargo = FarmStorage.data(farmer).harvest;
        deposit(cargo, inventory); farmer.swingHand(Hand.MAIN_HAND);
        return cargo.isEmpty();
    }
    static boolean hasPlantingStock(VillagerEntity farmer, FarmSite farm, CartEntity cart, Item seed) {
        if (!FarmFields.stable(farm, cart.getPos())) return seedSource(farmer, farm, cart, seed, 1) != null;
        var world = (ServerWorld)farmer.getWorld();
        for (var local : BINS) {
            var inventory = InventoryStorage.container(world, farm.at(local));
            if (inventory != null && inventory.count(seed) > 0) return true;
        }
        return false;
    }
    public static Stop seedSource(VillagerEntity farmer, FarmSite farm, CartEntity cart, Item seed) {
        return seedSource(farmer, farm, cart, seed, SEED_RESERVE);
    }
    public static Stop seedSource(VillagerEntity farmer, FarmSite farm, CartEntity cart, Item seed, int target) {
        if (cart.count(seed) >= target) return null;
        return find(farmer, farm, inventory -> inventory.count(seed) > 0);
    }
    private static Stop find(VillagerEntity farmer, FarmSite farm, java.util.function.Predicate<Inventory> usable) {
        var world = (ServerWorld)farmer.getWorld();
        for (var pos : bins(farmer, farm)) {
            var inventory = InventoryStorage.container(world, pos);
            if (inventory == null || !usable.test(inventory)) continue;
            for (var side : Direction.Type.HORIZONTAL) {
                var stand = VillagerWork.safeStation(farmer, Vec3d.ofBottomCenter(pos.offset(side)));
                if (stand != null && stand.squaredDistanceTo(Vec3d.ofCenter(pos)) < 9) return new Stop(pos, stand);
            }
        }
        return null;
    }
    public static void takeSeeds(VillagerEntity farmer, Stop stop, CartEntity cart, Item seed) {
        takeSeeds(farmer, stop, cart, seed, SEED_RESERVE);
    }
    public static void takeSeeds(VillagerEntity farmer, Stop stop, CartEntity cart, Item seed, int target) {
        if (farmer.squaredDistanceTo(stop.stand) > 4) return;
        var inventory = InventoryStorage.container((ServerWorld)farmer.getWorld(), stop.container); if (inventory == null) return;
        takeSeeds(farmer, inventory, seed, seedsNeeded(farmer, cart, seed, target));
        farmer.swingHand(Hand.MAIN_HAND);
    }
    /** Prepare the cart at the hand-in bay from the same loaded farm bins that receive the harvest. */
    public static void stockAtCart(VillagerEntity farmer, FarmSite farm, CartEntity cart, Item seed, int target) {
        if (!FarmFields.stable(farm, cart.getPos()) || farmer.squaredDistanceTo(cart) > 36) return;
        int needed = seedsNeeded(farmer, cart, seed, target);
        if (needed == 0) return;
        var world = (ServerWorld)farmer.getWorld();
        for (var pos : bins(farmer, farm)) {
            var inventory = InventoryStorage.container(world, pos);
            if (inventory != null) needed = takeSeeds(farmer, inventory, seed, needed);
            if (needed == 0) return;
        }
    }
    private static int seedsNeeded(VillagerEntity farmer, CartEntity cart, Item seed, int target) {
        var farm = FarmStorage.data(farmer).farm;
        int capacity = farm == null ? SEED_RESERVE : FarmFields.plots((ServerWorld)farmer.getWorld(), farm).get(0).plantingSpaces();
        int carried = FarmStorage.data(farmer).seeds.stream().filter(stack -> stack.isOf(seed)).mapToInt(ItemStack::getCount).sum();
        return Math.max(0, Math.min(capacity, target) - cart.count(seed) - carried);
    }
    private static int takeSeeds(VillagerEntity farmer, Inventory inventory, Item seed, int needed) {
        int before = needed;
        for (int slot = 0; slot < inventory.size() && needed > 0; slot++) if (inventory.getStack(slot).isOf(seed)) {
            var stack = inventory.removeStack(slot, needed);
            needed -= stack.getCount();
            if (!stack.isEmpty()) FarmStorage.data(farmer).seeds.add(stack);
        }
        if (needed < before) inventory.markDirty();
        return needed;
    }
    public static void refill(VillagerEntity farmer, CartEntity cart) {
        if (farmer.squaredDistanceTo(cart) > 36) return;
        var cargo = FarmStorage.data(farmer).seeds;
        cargo.forEach(stack -> InventoryStorage.insert(cart, stack)); cargo.removeIf(ItemStack::isEmpty);
        farmer.swingHand(Hand.MAIN_HAND);
    }
    /** Sort planting stock for the assigned crop before restocking the cart. */
    public static void selectSeed(VillagerEntity farmer, CartEntity cart, Item seed) {
        selectSeed(farmer, cart, seed, false);
    }
    private static boolean stowSeed(ItemStack stack, Item seed, boolean keepStarterWheat) {
        return SEEDS.contains(stack.getItem()) && !stack.isOf(seed) && !(keepStarterWheat && stack.isOf(Items.WHEAT_SEEDS));
    }
    static boolean roomAfterSorting(CartEntity cart, Item item, Item seed, boolean keepStarterWheat) {
        if (InventoryStorage.space(cart, item.getDefaultStack())) return true;
        for (int slot = 0; slot < cart.size(); slot++)
            if (stowSeed(cart.getStack(slot), seed, keepStarterWheat)) return true;
        return false;
    }
    static void selectSeed(VillagerEntity farmer, CartEntity cart, Item seed, boolean keepStarterWheat) {
        if (farmer.squaredDistanceTo(cart) > 36) return;
        var stock = FarmStorage.data(farmer);
        for (var iterator = stock.seeds.iterator(); iterator.hasNext();) {
            var stack = iterator.next();
            if (!stack.isOf(seed)) { stock.harvest.add(stack); iterator.remove(); }
        }
        for (int slot = 0; slot < cart.size(); slot++) {
            var stack = cart.getStack(slot);
            if (stowSeed(stack, seed, keepStarterWheat))
                stock.harvest.add(cart.removeStack(slot));
        }
    }
}
