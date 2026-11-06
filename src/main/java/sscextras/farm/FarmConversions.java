package sscextras.farm;

import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import sscextras.drake.DrakeOutpostOwnership;
import sscextras.events.NpcEvent;
import sscextras.events.VillagerWork;

/** One event coordinator, admitted only by a completed farm capture. */
public final class FarmConversions {
    private FarmConversions() { }
    /** A purchased/earned eye seal uses the same saved ritual at the worker's current farm station. */
    public static boolean requestBlinding(ServerPlayerEntity player, FarmSite farm) {
        var state = FarmConversionState.get(player.getServer()); var binding = FarmEquipment.collar(player);
        var body = sscextras.golem.DrakeGolemBody.get(player);
        if (state.admissions.containsKey(player.getUuid()) || binding == null || !binding.farm().equals(farm)
                || !binding.world().equals(player.getWorld().getRegistryKey()) || body == null || body.eyeless()) return false;
        var data = new FarmConversionState.Admission(); data.farm = farm; data.world = binding.world();
        data.blinding = true; data.service = true; data.ritual = new sscextras.rituals.RitualProgress();
        state.admissions.put(player.getUuid(), data); state.markDirty(); return true;
    }
    public static void delivered(ServerPlayerEntity player, FarmSite farm) {
        var state = FarmConversionState.get(player.getServer());
        var existing = state.admissions.get(player.getUuid());
        if (existing != null) return;
        var data = new FarmConversionState.Admission(); data.farm = farm; data.world = player.getWorld().getRegistryKey();
        if (sscextras.golem.DrakeGolem.is(player)) {
            FarmDiscipline.recaptured(player, farm); return;
        }
        state.admissions.put(player.getUuid(), data); state.markDirty();
    }
    public static boolean deliveredToPedestal(ServerPlayerEntity player,FarmSite farm,BlockPos pedestal) {
        if(!FarmStalls.assign(player,farm,pedestal))return false;
        delivered(player,farm);var state=FarmConversionState.get(player.getServer());var data=state.admissions.get(player.getUuid());
        if(data==null)return false;data.trainingStep=0;state.markDirty();FarmStalls.syncName(player);return true;
    }
    public static void hint(ServerPlayerEntity player, String line) { player.sendMessage(Text.translatable("message.ssc-extras.farm." + line), false); }
    public static List<VillagerEntity> residents(ServerWorld world, FarmSite farm) {
        var result = new ArrayList<VillagerEntity>();
        for (var villager : world.getEntitiesByClass(VillagerEntity.class, farm.area(), v -> v.isAlive() && !v.isBaby()
                && v.getCustomer() == null && v.getCommandTags().contains("ssc_extras_farm_farmer"))) {
            if (FarmStorage.data(villager).farm == null) {
                FarmStorage.identify(villager, farm);
            }
            if (farm.equals(FarmStorage.data(villager).farm)) result.add(villager);
        }
        return result;
    }
    public static boolean detained(ServerPlayerEntity player, FarmSite farm) {
        var area = new Box(farm.at(DrakeFarmLayout.WAITING_MIN), farm.at(DrakeFarmLayout.WAITING_MAX).add(1,5,1));
        return area.expand(1,0,1).contains(player.getPos());
    }
    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(FarmConversions::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            FarmLabor.interrupt(handler.player);
            var data = FarmConversionState.get(server).admissions.get(handler.player.getUuid());
            if (data != null && data.run != null) { data.run.finish(); data.run = null; }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            var state = FarmConversionState.get(server);
            state.admissions.values().forEach(data -> { if (data.run != null) { data.run.finish(); data.run = null; } });
            state.labor.values().forEach(data -> { if (data.run != null) { data.run.finish(); data.run = null; } });
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof VillagerEntity villager) {
                var data = FarmStorage.data(villager);
                for (var stack : data.cargo) if (!stack.isEmpty()) villager.dropStack(stack);
                for (var stack : data.harvest) if (!stack.isEmpty()) villager.dropStack(stack);
                for (var stack : data.seeds) if (!stack.isEmpty()) villager.dropStack(stack);
                data.cargo.clear(); data.harvest.clear(); data.seeds.clear();
            } else if (entity instanceof sscextras.golem.DrakeWorkerEntity worker) {
                FarmLabor.interrupt(worker); var state = FarmConversionState.get(worker.getServer());
                var data = state.labor.remove(worker.getUuid());
                if (data != null) for (int left = data.nativeEmeralds; left > 0; left -= 64)
                    worker.dropStack(new net.minecraft.item.ItemStack(net.minecraft.item.Items.EMERALD, Math.min(64, left)));
                state.markDirty();
            }
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof VillagerEntity villager && villager.getCommandTags().contains("ssc_extras_farm_farmer")
                    && DrakeOutpostOwnership.get(world.getServer()).assignments().owner(villager.getUuid()) == null)
                VillagerWork.releaseWorker(villager);
        });
    }
    public static void tick(MinecraftServer server) {
        for (var online : server.getPlayerManager().getPlayerList()) { FarmStalls.syncName(online); FarmCommands.tick(online); FarmLabor.tick(online); }
        var state = FarmConversionState.get(server);
        for (var iterator = state.admissions.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next(); var data = entry.getValue();
            var player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player == null || player.isDisconnected()) {
                if (data.run != null) { data.run.finish(); data.run = null; }
                continue;
            }
            // Old pending fourth-offence eye rituals become collar fittings. Already sealed eyes stay body-owned.
            if (data.blinding && !data.service) {
                if (data.run != null) data.run.finish();
                FarmCommands.request(player); iterator.remove(); state.markDirty(); continue;
            }
            var farmCollar = data.blinding ? FarmEquipment.collar(player) : null;
            boolean invalid = !player.isAlive() || player.isCreative() || !player.getWorld().getRegistryKey().equals(data.world)
                    || data.ritual == null && (player.isSpectator() || (data.trainingStep>=0&&data.trainingStep<2
                        ? !data.farm.contains(player.getBlockPos()) : !detained(player, data.farm)))
                    || data.blinding && (player.isSpectator() || !sscextras.golem.DrakeGolem.is(player)
                        || !(data.service ? data.farm.contains(player.getBlockPos()) : detained(player, data.farm)) || farmCollar == null
                        || !data.world.equals(farmCollar.world()) || !data.farm.equals(farmCollar.farm()));
            if (invalid) {
                if (data.run != null) data.run.finish();
                iterator.remove(); state.markDirty(); continue;
            }
            if (data.run != null && data.run.status() == NpcEvent.Status.FINISHED) data.run = null;
            if (data.ritual != null && data.ritual.finished()) {
                if (data.run != null) data.run.finish();
                if (data.activated && (server.getTicks() % 100 != 0 || !FarmStalls.assign(player, data.farm))) continue;
                iterator.remove(); state.markDirty(); continue;
            }
            if (data.run == null) {
                try { data.run = data.blinding ? new FarmBlindingRitual(player, data)
                        : data.ritual == null ? (data.trainingStep>=0&&data.trainingStep<2 ? new FarmFittingEvent(player,data) : new FarmTrainingEvent(player, data)) : new FarmGolemRitual(player, data); }
                catch (IllegalArgumentException invalidCheckpoint) {
                    // Unknown saved stage IDs must not replay an already physical soul transfer.
                    iterator.remove(); state.markDirty(); hint(player, "interrupted"); continue;
                }
            }
            if (data.run instanceof FarmFittingEvent fitting) fitting.tick();
            else if (data.run instanceof FarmTrainingEvent training) training.tick();
            else if (data.run instanceof FarmGolemRitual ritual) ritual.tick();
            else if (data.run instanceof FarmBlindingRitual blinding) blinding.tick();
        }
    }
}
