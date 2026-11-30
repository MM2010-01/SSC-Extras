package sscextras.events.farm;

import java.util.*;
import net.minecraft.block.*;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.items.inventory.InventoryStorage;
import sscextras.events.VillagerWork;
import sscextras.events.AssignedNpcEvent;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.items.statue.StatueCrates;
import sscextras.structures.farm.DrakeFarmLayout;
import sscextras.structures.farm.FarmSite;

/** Farm room policy. Undelivered stacks belong to the confiscating villager, never the player record. */
public final class FarmStorage {
    public static final BlockPos[] CHESTS = {
            new BlockPos(167,3,12), new BlockPos(167,9,12), new BlockPos(167,9,27),
            new BlockPos(181,3,12), new BlockPos(181,3,27), new BlockPos(181,9,12), new BlockPos(178,9,27)};
    public record Destination(BlockPos chest, Vec3d stand, boolean create) { }
    private FarmStorage() { }
    public static FarmResidentData data(VillagerEntity villager) { return ((FarmResidentData.Owner)villager).sscExtras$farmResident(); }
    /** Command tags are server-only; native tracking lets the client recognize the same farm interaction. */
    public static boolean isFarmer(net.minecraft.entity.Entity entity) {
        return entity instanceof VillagerEntity villager && (entity.getWorld().isClient
                ? ((FarmResidentData.Owner)villager).sscExtras$farmTrader()
                : villager.getCommandTags().contains("ssc_extras_farm_farmer") && data(villager).farm != null);
    }
    private static boolean modern(VillagerEntity villager) {
        var farm = data(villager).farm;
        return villager.getCommandTags().contains(FarmPlots.LAYOUT_TAG)
                || farm != null && villager.getWorld() instanceof ServerWorld world && FarmPlots.modern(world, farm);
    }
    public static BlockPos[] chests(VillagerEntity villager) { return modern(villager) ? DrakeFarmLayout.CHESTS : CHESTS; }
    public static void identify(VillagerEntity villager, FarmSite farm, int room) {
        var data = data(villager); data.farm = farm; data.room = room;
        if (data.spawnSlot < 0) data.spawnSlot = room;
        ((FarmResidentData.Owner)villager).sscExtras$farmTrader(farm != null);
    }
    /** Upgrade older tagged farmers through a loaded farm witness; the nearest authored room is the fallback. */
    public static void identify(VillagerEntity villager, FarmSite farm) {
        data(villager).farm = farm;
        var spawns = modern(villager) ? DrakeFarmLayout.FARMERS : DrakeFarmLayout.LEGACY_FARMERS;
        int closest = 0;
        for (int i = 1; i < spawns.length; i++)
            if (villager.squaredDistanceTo(Vec3d.ofBottomCenter(farm.at(spawns[i])))
                    < villager.squaredDistanceTo(Vec3d.ofBottomCenter(farm.at(spawns[closest])))) closest = i;
        identify(villager, farm, closest);
    }
    public static int room(VillagerEntity villager) {
        var data = data(villager);
        if (data.farm == null) return -1;
        var home = villager.getBrain().getOptionalMemory(MemoryModuleType.HOME).orElse(null);
        if (home != null && home.getDimension().equals(villager.getWorld().getRegistryKey()) && data.farm.contains(home.getPos())) {
            var beds = modern(villager) ? DrakeFarmLayout.BEDS : DrakeFarmLayout.LEGACY_BEDS;
            int best = 0;
            for (int i = 1; i < beds.length; i++)
                if (data.farm.at(beds[i]).getSquaredDistance(home.getPos())
                        < data.farm.at(beds[best]).getSquaredDistance(home.getPos())) best = i;
            data.room = best;
        }
        return data.room >= 0 && data.room < CHESTS.length ? data.room : 0;
    }
    public static void confiscate(ServerPlayerEntity player, VillagerEntity farmer) {
        var data = data(farmer);
        java.util.function.Predicate<ItemStack> carriedCore = stack -> sscextras.items.inventory.CarriedItemSearch.contains(stack,
                item -> item.isOf(sscextras.entities.guardian.GuardianCores.CORE),
                item -> sscextras.events.drakes.DrakeConfiscation.carriedChest(player,item));
        sscextras.events.drakes.DrakeConfiscation.takeInitial(player,data::take,carriedCore);
        for (var slot : EquipmentSlot.values()) if (slot.getType() == EquipmentSlot.Type.ARMOR) {
            var stack = player.getEquippedStack(slot);
            if (stack.isEmpty() || carriedCore.test(stack)) continue;
            player.equipStack(slot, ItemStack.EMPTY); data.take(stack);
        }
        player.getInventory().markDirty(); player.currentScreenHandler.sendContentUpdates();
    }
    private static boolean free(ServerWorld world, BlockPos pos) {
        return free(world, pos, null);
    }
    private static boolean free(ServerWorld world, BlockPos pos, VillagerEntity worker) {
        return world.isChunkLoaded(pos) && world.isInBuildLimit(pos) && world.isAir(pos) && world.isAir(pos.up())
                && world.getBlockState(pos.down()).isSideSolidFullSquare(world, pos.down(), Direction.UP)
                && world.getOtherEntities(worker, new Box(pos), e -> e.isAlive() && !e.isSpectator()).isEmpty();
    }
    static void confiscateTheft(ServerPlayerEntity player, FarmSite farm, java.util.function.Consumer<ItemStack> custody) {
        java.util.function.Predicate<ItemStack> keep = stack -> {
            if (stack.isEmpty() || sscextras.items.inventory.EmptySlot.isPlaceholder(stack)
                    || net.onixary.shapeShifterCurseFabric.additional_power.IsMorphScaleItemCondition.MSI_condition(null, stack)
                    || stack.isOf(sscextras.entities.guardian.GuardianCores.CORE)) return true;
            if (FarmProtection.stolenHere(stack, player.getServerWorld(), farm)) return false;
            return FarmItemReading.drone(player, stack) != FarmItemReading.IRRELEVANT;
        };
        sscextras.events.drakes.DrakeConfiscation.takeCarried(player, stack -> !stack.isEmpty()
                && !sscextras.items.inventory.CarriedItemSearch.contains(stack, keep,
                        item -> sscextras.events.drakes.DrakeConfiscation.carriedChest(player, item)), stack -> {
                    if (FarmProtection.stolenHere(stack, player.getServerWorld(), farm)) stack.removeSubNbt(FarmProtection.PROPERTY);
                    custody.accept(stack);
                });
    }
    static Vec3d approach(VillagerEntity farmer, BlockPos chest) {
        return approach(farmer, chest, pos -> true);
    }
    private static Vec3d approach(VillagerEntity farmer, BlockPos chest, java.util.function.Predicate<BlockPos> eligible) {
        Vec3d edge = null;
        for (var direction : Direction.Type.HORIZONTAL) {
            var at = chest.offset(direction);
            if (!eligible.test(at) || !free((ServerWorld)farmer.getWorld(), at, farmer)) continue;
            // Rooms may be farther away than a villager's native path search range.
            // The shared work navigator owns travel and its bounded stuck recovery.
            var stand = Vec3d.ofBottomCenter(at);
            // Leave room for native navigation to stop short while still crossing the workshop doorway.
            if (eligible.test(at.offset(direction))) return stand;
            if (edge == null) edge = stand;
        }
        return edge;
    }
    static boolean supplyContainer(ServerWorld world, BlockPos pos) {
        if (!world.isChunkLoaded(pos)) return false;
        var block = world.getBlockState(pos).getBlock();
        return (block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock)
                && InventoryStorage.container(world, pos) != null;
    }
    /** Search the loaded farm's block entities, including storage added by players. */
    static Destination nearestSupply(VillagerEntity farmer, java.util.function.Predicate<BlockPos> eligible) {
        var world = (ServerWorld)farmer.getWorld();
        var bounds = data(farmer).farm.bounds();
        var stores = new ArrayList<BlockPos>();
        for (int x = bounds.getMinX() >> 4; x <= bounds.getMaxX() >> 4; x++) {
            for (int z = bounds.getMinZ() >> 4; z <= bounds.getMaxZ() >> 4; z++) {
                var chunk = world.getChunkManager().getWorldChunk(x, z);
                if (chunk == null) continue;
                for (var pos : chunk.getBlockEntities().keySet())
                    if (bounds.contains(pos) && eligible.test(pos) && supplyContainer(world, pos)) stores.add(pos);
            }
        }
        stores.sort(Comparator.comparingDouble((BlockPos pos) -> farmer.squaredDistanceTo(Vec3d.ofCenter(pos)))
                .thenComparing(BlockPos::compareTo));
        for (var pos : stores) {
            var stand = approach(farmer, pos, eligible);
            if (stand != null) return new Destination(pos, stand, false);
        }
        return null;
    }
    private static List<BlockPos> nearby(BlockPos center) {
        var list = new ArrayList<BlockPos>();
        for (var pos : BlockPos.iterate(center.add(-3,0,-3), center.add(3,0,3))) list.add(pos.toImmutable());
        list.sort(Comparator.comparingDouble(center::getSquaredDistance)); return list;
    }
    private static Destination existing(VillagerEntity farmer, BlockPos center) {
        var data = data(farmer); var world = (ServerWorld)farmer.getWorld();
        for (var pos : nearby(center)) {
            var inventory = InventoryStorage.chest(world, pos);
            if (inventory == null || data.cargo.stream().noneMatch(stack -> InventoryStorage.space(inventory, stack))) continue;
            var stand = approach(farmer, pos);
            if (stand != null) return new Destination(pos, stand, false);
        }
        return null;
    }
    public static Destination destination(VillagerEntity farmer) {
        var data = data(farmer); int room = room(farmer);
        if (data.farm == null || data.cargo.isEmpty()) return null;
        var chests = chests(farmer);
        var center = data.farm.at(chests[room]);
        var found = existing(farmer, center);
        if (found != null) return found;
        // Keep expansion beside the room's authored chest, on its own floor and away from doorways.
        for (var pos : nearby(center)) {
            if (pos.getManhattanDistance(center) > 2 || !free((ServerWorld)farmer.getWorld(), pos)) continue;
            if (Direction.Type.HORIZONTAL.stream().anyMatch(d -> farmer.getWorld().getBlockState(pos.offset(d)).getBlock() instanceof DoorBlock)) continue;
            var stand = approach(farmer, pos);
            if (stand != null) return new Destination(pos, stand, true);
        }
        for (int i = 0; i < chests.length; i++) if (i != room) {
            found = existing(farmer, data.farm.at(chests[i]));
            if (found != null) return found;
        }
        return null;
    }
    public static boolean deliver(VillagerEntity farmer, Destination destination) {
        var world = (ServerWorld)farmer.getWorld();
        if (farmer.squaredDistanceTo(destination.stand()) > 4) return false;
        if (destination.create()) {
            if (!free(world, destination.chest())) return false;
            world.setBlockState(destination.chest(), Blocks.CHEST.getDefaultState().with(ChestBlock.FACING,
                    Direction.getFacing(destination.stand().x - destination.chest().getX(), 0,
                            destination.stand().z - destination.chest().getZ())), 3);
        }
        var inventory = InventoryStorage.chest(world, destination.chest());
        if (inventory == null) return false;
        var data = data(farmer);
        data.cargo.forEach(stack -> InventoryStorage.insert(inventory, stack)); data.cargo.removeIf(ItemStack::isEmpty);
        closeChest(farmer, destination.chest(), Hand.MAIN_HAND);
        return true;
    }
    private static void closeChest(VillagerEntity farmer, BlockPos pos, Hand hand) {
        farmer.swingHand(hand);
        farmer.getWorld().playSound(null, pos, net.minecraft.sound.SoundEvents.BLOCK_CHEST_CLOSE,
                net.minecraft.sound.SoundCategory.BLOCKS, .7f, 1);
    }
    static BlockPos bedroom(VillagerEntity farmer) {
        return data(farmer).farm.at(chests(farmer)[room(farmer)]);
    }
    static boolean canCarryBody(VillagerEntity farmer) {
        var hand = farmer.getOffHandStack();
        return data(farmer).crateChest == null && (hand.isEmpty() || hand.isOf(StatueCrates.ITEM) && hand.getCount() == 1 && StatueCrates.id(hand) == null);
    }
    static boolean packBody(VillagerEntity farmer, sscextras.entities.guardian.GuardianShellEntity body) {
        if (!canCarryBody(farmer)) return false;
        if (farmer.getOffHandStack().isEmpty()) farmer.setStackInHand(net.minecraft.util.Hand.OFF_HAND, StatueCrates.ITEM.getDefaultStack());
        if (!StatueCrates.packShell(farmer, body, net.minecraft.util.Hand.OFF_HAND)) return false;
        farmer.swingHand(net.minecraft.util.Hand.OFF_HAND);
        farmer.setEquipmentDropChance(EquipmentSlot.OFFHAND, 2); return true;
    }
    static boolean canStoreBody(VillagerEntity farmer) {
        if (!canCarryBody(farmer)) return false;
        var world = (ServerWorld)farmer.getWorld();
        var chest = bedroom(farmer);
        if (!world.isChunkLoaded(chest)) return true;
        var inventory = InventoryStorage.chest(world, chest);
        return inventory != null && InventoryStorage.space(inventory, StatueCrates.ITEM.getDefaultStack());
    }
    /** A filled offhand crate travels with its farmer, independently of the volunteer's connection. */
    public static boolean carryRoomCrate(VillagerEntity farmer) {
        var data = data(farmer);
        if (data.crateChest == null) return false;
        if (StatueCrates.id(farmer.getOffHandStack()) == null) {
            stopDelivery(farmer);
            data.crateChest = null;
            return false;
        }
        if (data.delivery == null) {
            if (farmer.age % 20 != 0 || farmer.getCustomer() != null || !farmer.isAlive()) return false;
            var trip = new RoomDelivery(farmer);
            if (!trip.start()) return false;
            data.delivery = trip;
        }
        if (data.delivery.step(data.crateChest)) return true;
        stopDelivery(farmer);
        return false;
    }
    public static void stopDelivery(VillagerEntity farmer) {
        var data = data(farmer);
        if (data.delivery != null) data.delivery.finish();
        data.delivery = null;
    }
    static final class RoomDelivery extends AssignedNpcEvent {
        private final VillagerEntity farmer;
        private Vec3d stand;
        RoomDelivery(VillagerEntity farmer) { this.farmer = farmer; }
        boolean start() {
            return reserve(DrakeOutpostOwnership.get(farmer.getServer()).assignments(), List.of(farmer.getUuid()));
        }
        boolean step(BlockPos chest) {
            if (farmer.getCustomer() != null) return false;
            var world = (ServerWorld)farmer.getWorld();
            if (!world.isChunkLoaded(chest)) {
                VillagerWork.walk(farmer, Vec3d.ofBottomCenter(chest), .85, VillagerWork.Recovery.NONE);
                return true;
            }
            var inventory = InventoryStorage.chest(world, chest);
            var crate = farmer.getOffHandStack();
            if (inventory == null || !InventoryStorage.space(inventory, crate)) return false;
            if (stand == null) stand = approach(farmer, chest);
            if (stand == null || !VillagerWork.walk(farmer, stand, .85, true)) return stand != null;
            InventoryStorage.insert(inventory, crate);
            if (crate.isEmpty()) {
                farmer.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
                data(farmer).crateChest = null;
                closeChest(farmer, chest, Hand.OFF_HAND);
            }
            return false;
        }
        @Override protected void releaseParticipants() { VillagerWork.releaseWorker(farmer); }
    }
}
