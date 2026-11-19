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
        sscextras.events.drakes.DrakeConfiscation.takeInitial(player,data::take);
        for (var slot : EquipmentSlot.values()) if (slot.getType() == EquipmentSlot.Type.ARMOR) {
            var stack = player.getEquippedStack(slot);
            if (stack.isEmpty()) continue;
            player.equipStack(slot, ItemStack.EMPTY); data.take(stack);
        }
        player.getInventory().markDirty(); player.currentScreenHandler.sendContentUpdates();
    }
    private static boolean free(ServerWorld world, BlockPos pos) {
        return world.isChunkLoaded(pos) && world.isInBuildLimit(pos) && world.isAir(pos) && world.isAir(pos.up())
                && world.getBlockState(pos.down()).isSideSolidFullSquare(world, pos.down(), Direction.UP)
                && world.getOtherEntities(null, new Box(pos), e -> e.isAlive() && !e.isSpectator()).isEmpty();
    }
    private static Vec3d approach(VillagerEntity farmer, BlockPos chest) {
        for (var direction : Direction.Type.HORIZONTAL) {
            var at = chest.offset(direction);
            if (!free((ServerWorld)farmer.getWorld(), at)) continue;
            // Rooms may be farther away than a villager's native path search range.
            // The shared work navigator owns travel and its bounded stuck recovery.
            return Vec3d.ofBottomCenter(at);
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
        farmer.swingHand(Hand.MAIN_HAND);
        world.playSound(null, destination.chest(), net.minecraft.sound.SoundEvents.BLOCK_CHEST_CLOSE,
                net.minecraft.sound.SoundCategory.BLOCKS, .7f, 1);
        return true;
    }
}
