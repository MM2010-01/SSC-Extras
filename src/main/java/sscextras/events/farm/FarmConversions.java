package sscextras.events.farm;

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
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.NpcEvent;
import sscextras.events.VillagerWork;
import sscextras.events.rituals.RitualProgress;
import sscextras.structures.farm.DrakeFarmLayout;
import sscextras.structures.farm.FarmSite;
import sscextras.items.farm.FarmEquipment;
import sscextras.structures.farm.FarmChamber;
import sscextras.structures.farm.FarmStalls;

/** Saved preparation, conversion and farm service share one event coordinator. */
public final class FarmConversions {
    private FarmConversions() { }
    private static final Map<ServerPlayerEntity, Map<String, Long>> HINT_TIMES = new WeakHashMap<>();
    private static final Set<String> REPEATED_HINTS = Set.of("pursuit_lost", "pursuit_found", "pursuit_escaped",
            "escape_spotted", "escape_marked", "escapee_spotted", "farmhouse_spotted", "escort_wait");
    /** A saved fitting, escort or chamber ritual takes precedence over spontaneous feral wandering. */
    public static boolean guiding(ServerPlayerEntity player) {
        var data = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        return data != null && !data.escaped && (data.ritual != null || data.trainingStep == 0 || data.trainingStep == 1);
    }
    /** During carving the petrified player is still the visible body of the soul in the guide's hand. */
    public static boolean carvingStatue(ServerPlayerEntity player) {
        var data = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        return data != null && !data.blinding && data.body == null && data.ritual != null
                && sscextras.entities.guardian.GuardianCores.record(player) != null;
    }
    /** Completed morphs bypass training; their existing preparation checkpoints remain intact. */
    public static boolean toChamber(ServerPlayerEntity player, FarmSite farm) {
        return sscextras.entities.player.bodymorph.MoldedDrake.complete(player) && !sscextras.entities.petrification.Petrification.stone(player);
    }
    /** Incomplete morphs can enter training without a previous farm admission. */
    public static boolean returnToPen(ServerPlayerEntity player, FarmSite farm) {
        if (sscextras.entities.golem.DrakeGolem.is(player) || sscextras.entities.petrification.Petrification.stone(player) || toChamber(player, farm)) return false;
        var data = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        if (data != null && (data.escaped || farm.equals(data.farm) && data.world.equals(player.getWorld().getRegistryKey()))
                && data.trainingStep == 0) return false;
        if (sscextras.entities.player.bodymorph.MoldedDrake.active(player)) return true;
        return data != null && (data.escaped || farm.equals(data.farm) && data.world.equals(player.getWorld().getRegistryKey()))
                && (data.trainingStep >= 1 || data.fittingAction == 8 || data.ritual != null);
    }
    public static boolean deliveredToPen(ServerPlayerEntity player, FarmSite farm) {
        if (!FarmDiscipline.escaped(player) && FarmDiscipline.belongsElsewhere(player, farm)
                || !returnToPen(player, farm) || !detained(player, farm)) return false;
        receiveTrainee(player, farm);
        delivered(player, farm);
        var state = FarmConversionState.get(player.getServer()); var data = state.admissions.get(player.getUuid());
        if (!farm.equals(data.farm) || !data.world.equals(player.getWorld().getRegistryKey())) return false;
        if (data.run != null) { data.run.finish(); data.run = null; }
        data.trainingStep = 2; data.ritual = null; state.markDirty(); return true;
    }
    public static boolean deliveredToChamber(ServerPlayerEntity player, FarmSite farm) {
        if (!FarmDiscipline.escaped(player) && FarmDiscipline.belongsElsewhere(player, farm)
                || !toChamber(player, farm) || !FarmChamber.contains(player, farm)) return false;
        if (FarmDiscipline.escaped(player)) {
            if (!FarmChamber.tie(player, farm)) return false;
            receiveTrainee(player, farm);
        }
        if (!beginChamber(player, farm)) return false;
        if (FarmChamber.tied(player, farm)) return true;
        return FarmChamber.tie(player, farm);
    }
    /** Called on arrival at the receiving station. Body progress and completed preparation stay with the drake. */
    private static void receiveTrainee(ServerPlayerEntity player, FarmSite farm) {
        var state = FarmConversionState.get(player.getServer());
        var data = state.admissions.get(player.getUuid());
        if (data == null || !data.escaped) return;
        data.world = player.getWorld().getRegistryKey();
        data.farm = farm;
        data.escaped = false;
        data.collecting = false;
        data.intakePedestal = null;
        data.pedestalTrial = false;
        state.markDirty();
    }
    /** Start at the player's actual location. Keep committed preparation and any existing chamber checkpoint. */
    public static boolean beginChamber(ServerPlayerEntity player, FarmSite farm) {
        var state = FarmConversionState.get(player.getServer());
        var data = state.admissions.get(player.getUuid());
        if (!chamberReady(player, data)) return false;
        if (data != null && (data.blinding || !farm.equals(data.farm) || !data.world.equals(player.getWorld().getRegistryKey()))) return false;
        if (data == null) {
            delivered(player, farm);
            data = state.admissions.get(player.getUuid());
            if (data == null) return false;
        }
        if (data.ritual == null) {
            if (data.run != null) data.run.finish();
            sscextras.events.drakes.DrakeFeralization.yieldToHandler(player);
            data.trainingStep = 2;
            data.bucket.reset();
            data.ritual = new RitualProgress();
            var ritual = new FarmGolemRitual(player, data);
            data.run = ritual;
            ritual.assignWorkers();
            state.markDirty();
        }
        return true;
    }
    /** Older integrations may still pass the farmer who handled the previous stage. */
    @Deprecated
    public static boolean beginChamber(ServerPlayerEntity player, FarmSite farm, UUID previousCaretaker) {
        return beginChamber(player, farm);
    }
    public static String startPetrificationCommand(ServerPlayerEntity player) {
        if (!player.isAlive() || player.isSpectator() || player.isCreative()) return "farm_survival";
        var world = player.getServerWorld();
        var farm = FarmSite.containing(world, player.getBlockPos());
        if (farm == null) return "farm_required";
        var table = DrakeOutpostOwnership.get(player.getServer()).assignments();
        var data = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        if (table.owner(player.getUuid()) != null || data != null && (data.ritual != null || !farm.equals(data.farm))
                || player.hasVehicle() || player.hasPassengers()
                || sscextras.events.drakes.DrakeLeashing.attached(player) && !FarmChamber.tied(player, farm)
                || sscextras.entities.player.PlayerControl.active(player) || sscextras.entities.player.SscTransforms.transforming(player)) return "busy";
        if (!chamberReady(player, data)) return "farm_drake_required";
        if (!FarmChamber.available(player, farm, null)
                || residents(world, farm).stream().filter(v -> table.owner(v.getUuid()) == null
                    && FarmGolemRitual.canAttend(v, player)).limit(3).count() < 3) return "farm_unavailable";
        return beginChamber(player, farm) ? null : "busy";
    }
    static boolean chamberReady(ServerPlayerEntity player, FarmConversionState.Admission data) {
        return !sscextras.entities.petrification.Petrification.stone(player)
                && (sscextras.entities.player.bodymorph.MoldedDrake.complete(player)
                    || sscextras.entities.drakes.EarthenDrake.stage(player) >= (data != null && data.permanentDrake ? 3 : 2));
    }
    /** A purchased/earned eye seal uses the same saved ritual at the worker's current farm station. */
    public static boolean requestBlinding(ServerPlayerEntity player, FarmSite farm) {
        var state = FarmConversionState.get(player.getServer()); var binding = FarmEquipment.collar(player);
        var body = sscextras.entities.golem.DrakeGolemBody.get(player);
        if (state.admissions.containsKey(player.getUuid()) || binding == null || !binding.farm().equals(farm)
                || !binding.world().equals(player.getWorld().getRegistryKey()) || body == null || body.eyeless()) return false;
        var data = new FarmConversionState.Admission(); data.farm = farm; data.world = binding.world();
        data.blinding = true; data.service = true; data.ritual = new sscextras.events.rituals.RitualProgress();
        state.admissions.put(player.getUuid(), data); state.markDirty(); return true;
    }
    public static void delivered(ServerPlayerEntity player, FarmSite farm) {
        var state = FarmConversionState.get(player.getServer());
        var existing = state.admissions.get(player.getUuid());
        if (existing != null) return;
        var data = new FarmConversionState.Admission(); data.farm = farm; data.world = player.getWorld().getRegistryKey();
        if (sscextras.entities.golem.DrakeGolem.is(player)) {
            FarmDiscipline.recaptured(player, farm); return;
        }
        state.admissions.put(player.getUuid(), data); state.markDirty();
    }
    static boolean powerTheft(ServerPlayerEntity player, FarmSite farm, BlockPos dock) {
        var state = FarmConversionState.get(player.getServer());
        if (state.admissions.containsKey(player.getUuid()) || FarmDiscipline.belongsElsewhere(player, farm)) return false;
        var data = new FarmConversionState.Admission();
        data.world = player.getWorld().getRegistryKey();
        data.farm = farm;
        data.housing = FarmConversionState.Housing.POWER_THEFT;
        data.trainingStep = 0;
        var available = FarmStalls.available(player, farm);
        data.intakePedestal = available.contains(dock) ? dock : available.stream().findFirst().orElse(null);
        state.admissions.put(player.getUuid(), data);
        state.markDirty();
        return true;
    }
    public static boolean deliveredToPedestal(ServerPlayerEntity player,FarmSite farm,BlockPos pedestal) {
        var pending = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        if (pending != null && pending.housing == FarmConversionState.Housing.POWER_THEFT
                && pending.farm.equals(farm) && pending.world.equals(player.getWorld().getRegistryKey())) {
            pending.intakePedestal = pedestal;
            FarmConversionState.get(player.getServer()).markDirty();
            return true; // The farmer fits this worker after the Guardian releases its hold.
        }
        if (sscextras.entities.golem.DrakeGolem.is(player) && !FarmDiscipline.registeredAt(player, farm))
            return FarmVolunteers.houseGolem(player, farm, pedestal, player.getInventory()::offerOrDrop);
        if (!FarmDiscipline.escaped(player) && FarmDiscipline.belongsElsewhere(player, farm)) return false;
        if(!FarmStalls.assign(player,farm,pedestal))return false;
        // The common delivery callback counts a golem's strike exactly once, after physical arrival.
        if(sscextras.entities.golem.DrakeGolem.is(player))return true;
        receiveTrainee(player, farm);
        delivered(player,farm);var state=FarmConversionState.get(player.getServer());var data=state.admissions.get(player.getUuid());
        if(data==null)return false;
        if(data.run!=null){data.run.finish();data.run=null;}
        if(data.ritual==null){data.intakePedestal=null;data.trainingStep=0;}
        state.markDirty();FarmStalls.syncName(player);return true;
    }
    public static void hint(ServerPlayerEntity player, String line) {
        if (REPEATED_HINTS.contains(line)) {
            long now = player.getWorld().getTime();
            var times = HINT_TIMES.computeIfAbsent(player, p -> new HashMap<>()); var last = times.get(line);
            if (last != null && now >= last && now - last < 60 * 20) return;
            times.put(line, now);
        }
        FarmText.chat(player, line);
    }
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
    public static boolean detained(net.minecraft.entity.Entity player, FarmSite farm) {
        var area = new Box(farm.at(DrakeFarmLayout.WAITING_MIN), farm.at(DrakeFarmLayout.WAITING_MAX).add(1,5,1));
        return area.contains(player.getPos());
    }
    public static void register() {
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof VillagerEntity villager) FarmStorage.stopDelivery(villager);
            if (entity instanceof VillagerEntity villager && FarmStorage.data(villager).recovery != null)
                FarmStorage.data(villager).recovery.finish();
        });
        ServerTickEvents.END_SERVER_TICK.register(FarmConversions::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            FarmDiscipline.clear(handler.player);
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
                FarmCommunity.farmerDied(villager);
            } else if (entity instanceof sscextras.entities.golem.DrakeWorkerEntity worker) {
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
        var state = FarmConversionState.get(server);
        if (server.getTicks() % 20 == 0) FarmCommunity.tick(server);
        for (var online : server.getPlayerManager().getPlayerList()) {
            if (server.getTicks() % 20 == 0) {
                FarmerTravelOffers.recordVisit(online);
                FarmDiscipline.checkDeparture(online, null);
                FarmVolunteers.notice(online);
            } else {
                var admission = state.admissions.get(online.getUuid());
                if (admission != null && !admission.escaped && admission.ritual == null && (!admission.farm.pursuitRange(online.getPos())
                        || !online.getWorld().getRegistryKey().equals(admission.world))) FarmDiscipline.checkDeparture(online, null);
            }
            FarmStalls.syncName(online); FarmCommands.tick(online); FarmLabor.tick(online);
        }
        for (var iterator = state.admissions.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next(); var data = entry.getValue();
            var player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player == null || player.isDisconnected()) {
                if (data.run != null) { data.run.finish(); data.run = null; }
                continue;
            }
            if (data.escaped) continue;
            // Old pending fourth-offence eye rituals become collar fittings. Already sealed eyes stay body-owned.
            if (data.blinding && !data.service) {
                if (data.run != null) data.run.finish();
                FarmCommands.request(player); iterator.remove(); state.markDirty(); continue;
            }
            var farmCollar = data.blinding ? FarmEquipment.collar(player) : null;
            if (data.collecting && data.farm.contains(player.getBlockPos())) { data.collecting = false; state.markDirty(); }
            boolean invalid = !player.isAlive() || player.isCreative() || !player.getWorld().getRegistryKey().equals(data.world)
                    || data.ritual == null && (player.isSpectator() && !data.switchingCore() || !data.farm.pursuitRange(player.getPos()))
                    || data.ritual == null && data.permanentDrake && sscextras.entities.drakes.EarthenDrake.stage(player) < 0
                    || data.intakePedestal != null && !data.collecting && data.housing != FarmConversionState.Housing.POWER_THEFT
                        && !data.farm.contains(player.getBlockPos())
                    || data.blinding && (player.isSpectator() || !sscextras.entities.golem.DrakeGolem.is(player)
                        || !(data.service ? data.farm.contains(player.getBlockPos()) : detained(player, data.farm)) || farmCollar == null
                        || !data.world.equals(farmCollar.world()) || !data.farm.equals(farmCollar.farm()));
            if (invalid) {
                if (data.run != null) data.run.finish();
                if (carvingStatue(player)) sscextras.entities.guardian.GuardianCores.revert(player);
                FarmDiscipline.clear(player);
                iterator.remove(); state.markDirty(); continue;
            }
            if (data.run != null && data.run.status() == NpcEvent.Status.FINISHED) data.run = null;
            if (data.ritual == null && data.housing == FarmConversionState.Housing.NONE && !data.collecting && FarmDiscipline.trainingEscape(player, data)) continue;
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
            if (data.run instanceof FarmFittingEvent fitting) {
                fitting.tick();
                if (fitting.admissionEnded()) { iterator.remove(); state.markDirty(); }
            }
            else if (data.run instanceof FarmTrainingEvent training) training.tick();
            else if (data.run instanceof FarmGolemRitual ritual) ritual.tick();
            else if (data.run instanceof FarmBlindingRitual blinding) blinding.tick();
        }
    }
}
