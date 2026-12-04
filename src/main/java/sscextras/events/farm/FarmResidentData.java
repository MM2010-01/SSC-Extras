package sscextras.events.farm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import sscextras.structures.farm.FarmSite;
import sscextras.structures.farm.FarmMaintenance;

/** The villager's native entity NBT owns its assigned room and undelivered possessions. */
public final class FarmResidentData {
    public interface Owner {
        FarmResidentData sscExtras$farmResident();
        boolean sscExtras$farmTrader();
        void sscExtras$farmTrader(boolean value);
    }
    public FarmSite farm;
    public int room = -1, spawnSlot = -1;
    public BlockPos crateChest;
    long retryTravelMapAt;
    boolean hideTravelOffers;
    sscextras.structures.farm.FarmDestination.MapSearch mapSearch;
    FarmExplorerChart chart;
    public boolean mapPending() { return mapSearch != null || chart != null; }
    public void closeTravelShop() { hideTravelOffers = false; }
    FarmStorage.RoomDelivery delivery;
    FarmCoreRecovery recovery;
    java.util.UUID recoveryCore;
    public final List<ItemStack> cargo = new ArrayList<>();
    public final List<ItemStack> harvest = new ArrayList<>(), seeds = new ArrayList<>();
    public final FarmMaintenance.Work maintenance = new FarmMaintenance.Work();
    public final FarmResidentPatrol patrol = new FarmResidentPatrol();
    public int waterTicks;
    public void take(ItemStack stack) { if (!stack.isEmpty()) cargo.add(stack); }
    public void read(NbtCompound tag) {
        mapSearch = null;
        chart = null;
        hideTravelOffers = false;
        retryTravelMapAt = 0;
        recoveryCore = tag.containsUuid("RecoveryCore") ? tag.getUuid("RecoveryCore") : null;
        farm = tag.contains("Origin") ? new FarmSite(BlockPos.fromLong(tag.getLong("Origin"))) : null;
        room = tag.contains("Room") ? tag.getInt("Room") : -1;
        spawnSlot = tag.contains("SpawnSlot") ? tag.getInt("SpawnSlot") : room;
        crateChest = tag.contains("CrateChest") ? BlockPos.fromLong(tag.getLong("CrateChest")) : null;
        cargo.clear();
        for (var entry : tag.getList("Cargo", NbtElement.COMPOUND_TYPE)) take(ItemStack.fromNbt((NbtCompound)entry));
        readItems(tag, "Harvest", harvest); readItems(tag, "Seeds", seeds);
    }
    public NbtCompound write() {
        var tag = new NbtCompound();
        if (recoveryCore != null) tag.putUuid("RecoveryCore", recoveryCore);
        if (farm != null) tag.putLong("Origin", farm.origin().asLong());
        tag.putInt("Room", room);
        tag.putInt("SpawnSlot", spawnSlot);
        if (crateChest != null) tag.putLong("CrateChest", crateChest.asLong());
        var items = new NbtList();
        for (var stack : cargo) if (!stack.isEmpty()) items.add(stack.writeNbt(new NbtCompound()));
        tag.put("Cargo", items); writeItems(tag, "Harvest", harvest); writeItems(tag, "Seeds", seeds); return tag;
    }
    private static void readItems(NbtCompound tag, String key, List<ItemStack> target) {
        target.clear();
        for (var value : tag.getList(key, NbtElement.COMPOUND_TYPE)) {
            var stack = ItemStack.fromNbt((NbtCompound)value); if (!stack.isEmpty()) target.add(stack);
        }
    }
    private static void writeItems(NbtCompound tag, String key, List<ItemStack> stacks) {
        var items = new NbtList(); for (var stack : stacks) if (!stack.isEmpty()) items.add(stack.writeNbt(new NbtCompound()));
        tag.put(key, items);
    }
}
