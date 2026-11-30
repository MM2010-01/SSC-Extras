package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import sscextras.events.guardian.GuardianWorldState;
import sscextras.items.farm.FarmEquipment;
import sscextras.structures.farm.*;

/** Site-owned records outlive unloaded residents, offline workers and the destruction of the farm. */
public final class FarmCommunity {
    private record Casualty(int slot, BlockPos near) { }
    private final Map<UUID, Casualty> fallen = new HashMap<>();
    private long replaceAfter;
    private boolean abandoned;
    final Set<UUID> thefts = new HashSet<>();
    final List<ItemStack> custody = new ArrayList<>();
    private final Set<UUID> releases = new HashSet<>();

    static FarmCommunity get(ServerWorld world, FarmSite farm) {
        var state = FarmConversionState.get(world.getServer());
        return state.communities.computeIfAbsent(GlobalPos.create(world.getRegistryKey(), farm.origin()), key -> new FarmCommunity());
    }
    public static boolean abandoned(MinecraftServer server, FarmEquipment.Binding binding) {
        var site = FarmConversionState.get(server).communities.get(GlobalPos.create(binding.world(), binding.farm().origin()));
        return site != null && site.abandoned;
    }
    public static boolean abandoned(ServerWorld world, FarmSite farm) {
        return abandoned(world.getServer(), new FarmEquipment.Binding(world.getRegistryKey(), farm));
    }
    static void farmerDied(VillagerEntity farmer) {
        if (!FarmStorage.isFarmer(farmer) || !(farmer.getWorld() instanceof ServerWorld world)) return;
        var data = FarmStorage.data(farmer);
        var site = get(world, data.farm);
        if (site.abandoned) return;
        int slot = data.spawnSlot;
        if (slot < 0 || slot >= DrakeFarmLayout.FARMERS.length) {
            FarmStorage.identify(farmer, data.farm);
            slot = data.room;
        }
        // Old residents can share a saved room. The deceased villager's UUID identifies each replacement.
        if (site.fallen.putIfAbsent(farmer.getUuid(), new Casualty(slot, farmer.getBlockPos())) != null) return;
        site.replaceAfter = world.getTime() + 300;
        FarmConversionState.get(world.getServer()).markDirty();
        site.checkAbandoned(world, data.farm);
    }
    static void guardDied(MinecraftServer server, GlobalPos post, FarmSite farm) {
        var state = FarmConversionState.get(server);
        var site = state.communities.get(GlobalPos.create(post.getDimension(), farm.origin()));
        var world = server.getWorld(post.getDimension());
        if (site != null && world != null) site.checkAbandoned(world, farm);
    }
    private void checkAbandoned(ServerWorld world, FarmSite farm) {
        if (abandoned || fallen.size() < DrakeFarmLayout.FARMERS.length) return;
        var server = world.getServer();
        var state = FarmConversionState.get(server);
        for (var home : DrakeFarmLayout.GUARDIAN_HOMES)
            if (!state.brokenGuards.containsKey(GlobalPos.create(world.getRegistryKey(), farm.at(home)))) return;
        if (!FarmConversions.residents(world, farm).isEmpty()) return;
        abandoned = true;
        thefts.clear();
        var binding = new FarmEquipment.Binding(world.getRegistryKey(), farm);
        state.stalls.forEach((id, claim) -> {
            if (claim.world().equals(binding.world()) && claim.farm().equals(farm)) releases.add(id);
        });
        state.labor.forEach((id, account) -> { if (binding.equals(account.binding)) releases.add(id); });
        state.admissions.entrySet().removeIf(entry -> {
            var admission = entry.getValue();
            if (!admission.world.equals(binding.world()) || !farm.equals(admission.farm)) return false;
            releases.add(entry.getKey());
            if (admission.run != null) admission.run.finish();
            return true;
        });
        var souls = GuardianWorldState.get(server);
        for (var soul : souls.cores.values()) if (releases.contains(soul.owner) && !soul.destroyed) soul.releasedFromFarm = true;
        souls.markDirty();
        for (var id : releases) {
            FarmStalls.release(server, id, binding);
            var account = state.labor.get(id);
            if (account != null && binding.equals(account.binding)) {
                if (account.run != null) { account.run.finish(); account.run = null; }
                account.freedomPaid = true;
            }
        }
        state.markDirty();
    }
    static void tick(MinecraftServer server) {
        var state = FarmConversionState.get(server);
        state.communities.forEach((key, site) -> {
            var world = server.getWorld(key.getDimension());
            if (world == null) return;
            var farm = new FarmSite(key.getPos());
            if (site.abandoned) {
                var binding = new FarmEquipment.Binding(key.getDimension(), farm);
                site.releases.removeIf(id -> {
                    if (world.getEntity(id) instanceof sscextras.entities.golem.DrakeWorkerEntity worker) {
                        FarmLabor.freeNative(worker); state.markDirty(); return true;
                    }
                    var player = server.getPlayerManager().getPlayer(id);
                    if (player == null || !FarmLabor.releaseAbandoned(player, binding)) return false;
                    FarmConversions.hint(player, "abandoned");
                    state.markDirty(); return true;
                });
            } else if (!site.fallen.isEmpty() && world.getTime() >= site.replaceAfter) {
                int version = FarmPlots.layoutVersion(world, farm);
                var spawns = version >= 2 ? DrakeFarmLayout.FARMERS : DrakeFarmLayout.LEGACY_FARMERS;
                site.fallen.values().removeIf(death -> {
                    var home = farm.at(spawns[death.slot()]);
                    var near = death.near();
                    boolean spawned = farm.contains(near) && world.shouldTickEntity(near) && DrakeFarmPiece.spawnFarmer(world,
                            farm, death.slot(), version, Vec3d.ofBottomCenter(near), SpawnReason.EVENT);
                    if (!spawned && !home.equals(near) && world.shouldTickEntity(home))
                        spawned = DrakeFarmPiece.spawnFarmer(world, farm, death.slot(), version, Vec3d.ofBottomCenter(home), SpawnReason.EVENT);
                    if (!spawned) {
                        var worker = world.getPlayers(p -> p.isAlive() && !p.isSpectator() && farm.contains(p.getBlockPos())
                                && FarmDiscipline.registeredAt(p, farm)).stream()
                                .min(Comparator.comparingDouble(p -> p.squaredDistanceTo(Vec3d.ofBottomCenter(near))));
                        if (worker.isPresent()) spawned = DrakeFarmPiece.spawnFarmer(world, farm, death.slot(), version,
                                worker.get().getPos(), SpawnReason.EVENT);
                    }
                    if (spawned) state.markDirty();
                    return spawned;
                });
            }
            if (!site.custody.isEmpty()) {
                var farmers = FarmConversions.residents(world, farm);
                if (!farmers.isEmpty()) {
                    site.custody.forEach(FarmStorage.data(farmers.get(0))::take);
                    site.custody.clear(); state.markDirty();
                } else if (site.abandoned) {
                    var depot = farm.at(DrakeFarmLayout.CHESTS[0]);
                    if (world.shouldTickEntity(depot)) {
                        var chest = sscextras.items.inventory.InventoryStorage.chest(world, depot);
                        for (var stack : site.custody) {
                            if (chest != null) sscextras.items.inventory.InventoryStorage.insert(chest, stack);
                            if (!stack.isEmpty()) net.minecraft.block.Block.dropStack(world, depot.up(), stack);
                        }
                        site.custody.clear(); state.markDirty();
                    }
                }
            }
        });
    }
    static FarmCommunity read(NbtCompound tag) {
        var result = new FarmCommunity();
        result.abandoned = tag.getBoolean("Abandoned"); result.replaceAfter = tag.getLong("ReplaceAfter");
        for (var value : tag.getList("Fallen", NbtElement.COMPOUND_TYPE)) {
            var slot = (NbtCompound)value;
            int index = slot.getInt("Slot");
            if (index >= 0 && index < DrakeFarmLayout.FARMERS.length) {
                var farmer = slot.containsUuid("Farmer") ? slot.getUuid("Farmer") : new UUID(0, index + 1);
                result.fallen.put(farmer, new Casualty(index, BlockPos.fromLong(slot.getLong("Near"))));
            }
        }
        for (var id : tag.getList("Thefts", NbtElement.INT_ARRAY_TYPE)) result.thefts.add(NbtHelper.toUuid(id));
        for (var id : tag.getList("Releases", NbtElement.INT_ARRAY_TYPE)) result.releases.add(NbtHelper.toUuid(id));
        for (var stack : tag.getList("Custody", NbtElement.COMPOUND_TYPE)) result.custody.add(ItemStack.fromNbt((NbtCompound)stack));
        return result;
    }
    NbtCompound write() {
        var tag = new NbtCompound(); tag.putBoolean("Abandoned", abandoned); tag.putLong("ReplaceAfter", replaceAfter);
        var deaths = new NbtList(); fallen.forEach((farmer, death) -> {
            var slot = new NbtCompound(); slot.putUuid("Farmer", farmer); slot.putInt("Slot", death.slot());
            slot.putLong("Near", death.near().asLong()); deaths.add(slot);
        });
        tag.put("Fallen", deaths);
        var incidents = new NbtList(); thefts.forEach(id -> incidents.add(NbtHelper.fromUuid(id))); tag.put("Thefts", incidents);
        var pending = new NbtList(); releases.forEach(id -> pending.add(NbtHelper.fromUuid(id))); tag.put("Releases", pending);
        var stacks = new NbtList(); custody.forEach(stack -> stacks.add(stack.writeNbt(new NbtCompound()))); tag.put("Custody", stacks);
        return tag;
    }
}
