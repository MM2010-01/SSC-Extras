package sscextras.events.farm;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.blocks.pedestal.*;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.guardian.*;
import sscextras.events.AssignedNpcEvent;
import sscextras.events.VillagerWork;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.guardian.GuardianRecovery;
import sscextras.events.guardian.GuardianWorldState;
import sscextras.items.farm.FarmEquipment;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.items.golem.GolemCoreItem;
import sscextras.items.statue.StatueCrates;
import sscextras.items.statue.StatueWorldState;
import sscextras.structures.farm.*;

/** The retriever keeps the physical core while a second resident prepares its Drake pedestal. */
public final class FarmCoreRecovery extends AssignedNpcEvent {
    private static final String ANNOUNCED = "ssc_extras_farm_core_noticed";
    private enum Duty { FETCH_CORE, PREPARE_BODY, REPAIR_GUARD }
    private final VillagerEntity farmer;
    private final ServerWorld world;
    private final FarmSite farm;
    private final UUID identity;
    private final ServerPlayerEntity player;
    private final FarmStalls.Claim stall;
    private final GolemCoreItem.Post post;
    private VillagerEntity preparer;
    private BlockPos home;
    private ItemEntity source;
    private UUID workingOn;
    private int gesture;

    private FarmCoreRecovery(VillagerEntity farmer, ItemEntity drop, ServerPlayerEntity player, FarmSite farm, FarmStalls.Claim stall, GolemCoreItem.Post post) {
        this.farmer = farmer; this.world = (ServerWorld)farmer.getWorld(); this.source = drop;
        this.player = player; this.stall = stall; this.post = post; this.farm = farm;
        if (stall != null) home = FarmStalls.home(world, farm, stall.stall());
        identity = player == null ? post.body() : GuardianCores.record(player).id;
    }
    public static FarmStalls.Claim claim(ServerPlayerEntity player) {
        var core = GuardianCores.record(player);
        return core != null && !core.destroyed && !core.releasedFromFarm && DrakeGolem.is(player)
                && !FarmDiscipline.escaped(player) ? FarmStalls.claim(player) : null;
    }
    private static FarmCoreRecovery run(ServerPlayerEntity player) {
        var event = DrakeOutpostOwnership.get(player.getServer()).assignments().owner(player.getUuid());
        return event instanceof FarmCoreRecovery recovery && recovery.player == player ? recovery : null;
    }
    public static boolean assigned(ServerPlayerEntity player) { return run(player) != null; }
    public static boolean carrying(VillagerEntity farmer, UUID core) { return core.equals(FarmStorage.data(farmer).recoveryCore); }
    /** Unregistered souls enter only through a physical farm drop or its verified resident handoff. */
    public static FarmSite intakeFarm(ServerPlayerEntity player, ItemEntity drop, VillagerEntity bearer) {
        var admission = FarmConversionState.get(player.getServer()).admissions.get(player.getUuid());
        if (FarmStalls.claim(player) != null || admission != null && !admission.escaped) return null;
        if (drop == null) return bearer != null && FarmCoreBearer.ready(player, bearer)
                && carrying(bearer, GuardianCores.id(bearer.getMainHandStack()))
                ? FarmStorage.data(bearer).farm : null;
        var event = run(player);
        if (event != null && event.world == drop.getWorld() && event.farm.contains(drop.getBlockPos())) return event.farm;
        var world = (ServerWorld)drop.getWorld();
        var site = FarmSite.containing(world, drop.getBlockPos());
        return site != null && !FarmCommunity.abandoned(world, site) ? site : null;
    }
    public static void suspend(ServerPlayerEntity player) {
        var event = run(player); if (event != null) event.finish();
    }
    private static VillagerEntity available(ServerWorld world, FarmSite farm, Vec3d near, Duty duty) {
        var workers = FarmConversions.residents(world, farm);
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        workers.removeIf(v -> {
            var job = jobs.owner(v.getUuid());
            boolean repairing = duty != Duty.REPAIR_GUARD && FarmStorage.data(v).maintenance.owns(job);
            return v.isAiDisabled() || v.getTarget() != null || v.hasVehicle() || (duty != Duty.FETCH_CORE && !FarmStorage.canCarryBody(v))
                    || (repairing ? !VillagerWork.canCarryProp(v) : job != null || VillagerWork.isWorker(v) || !v.getMainHandStack().isEmpty());
        });
        return FarmResidentPatrol.attendant(workers, -1, near);
    }
    private boolean start() {
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        var duty = player == null ? GuardianPedestal.reservation(world, post.home()) : player.getUuid();
        if (player != null && jobs.owner(duty) == null && jobs.owner(identity) == null)
            FarmStorage.data(farmer).maintenance.stop();
        if (!reserve(jobs, List.of(identity, duty, farmer.getUuid()))) return false;
        FarmStorage.data(farmer).recovery = this; farmer.wakeUp();
        VillagerWork.markWorker(farmer); resume(); return true;
    }
    public static void recover(ServerPlayerEntity player, GuardianWorldState.Core core, FarmSite farm, FarmStalls.Claim stall, ItemEntity drop, VillagerEntity bearer) {
        var world = player.getServer().getWorld(stall == null ? core.world : stall.world());
        if (world == null) return;
        var event = run(player);
        if (event != null && (world != event.world || !farm.equals(event.farm) || !Objects.equals(stall, event.stall) || drop != null && event.source != drop
                || bearer != null && event.farmer != bearer)) { event.finish(); event = null; }
        if (drop != null && (drop.getWorld() != world || !farm.contains(drop.getBlockPos()))) {
            if (event != null) { event.finish(); event = null; }
            if (stall == null || core.farmReturnByPlayer || !GuardianRecovery.traderDue(core, drop)) return;
            var home = FarmStalls.home(world, farm, stall.stall());
            world.getChunk(home);
            var recipient = available(world, farm, Vec3d.ofCenter(home), Duty.FETCH_CORE);
            if (recipient != null) {
                var handoff = new FarmCoreRecovery(recipient, drop, player, farm, stall, null);
                if (handoff.start()) event = handoff;
            }
            if (event != null && event.pickUp(drop)) {
                GuardianRecovery.returned(player, core);
                FarmText.chat(player, "core_returned_handler");
                event.step(); return;
            }
            if (event != null) event.finish();
            if (DrakePedestal.intact(world, home)) {
                var at = DrakePedestal.position(home, world.getBlockState(home));
                if (GuardianRecovery.returnDrop(drop, world, at) != null) {
                    GuardianRecovery.returned(player, core);
                    FarmText.chat(player, "core_returned", stall.stall() + 1);
                }
            }
            return;
        }
        if (event == null) {
            var worker = drop == null ? bearer : available(world, farm, drop.getPos(), Duty.FETCH_CORE);
            if (worker == null || worker.getWorld() != world || !farm.equals(FarmStorage.data(worker).farm)
                    || drop == null && !core.id.equals(FarmStorage.data(worker).recoveryCore)) return;
            event = new FarmCoreRecovery(worker, drop, player, farm, stall, null);
            if (!event.start()) return;
            if (drop != null && drop.addCommandTag(ANNOUNCED))
                FarmText.chat(player, stall == null ? "core_found" : "core_rescue");
        }
        event.step();
    }
    public static void offeredGuard(ItemEntity drop) {
        if (!(drop.getWorld() instanceof ServerWorld world) || !drop.isAlive()) return;
        var post = GolemCoreItem.post(drop.getStack(), world);
        if (post == null || !post.farm().contains(drop.getBlockPos())) return;
        drop.setNeverDespawn();
        if (DrakeOutpostOwnership.get(world.getServer()).assignments().owner(post.body()) != null) return;
        var farmer = available(world, post.farm(), drop.getPos(), Duty.REPAIR_GUARD);
        if (farmer != null) new FarmCoreRecovery(farmer, drop, null, post.farm(), null, post).start();
    }
    public static boolean tickGuardBearer(VillagerEntity farmer, FarmResidentData data) {
        if (data.recovery != null) {
            if (data.recovery.player == null) data.recovery.step();
            return data.recovery != null;
        }
        if (data.recoveryCore == null || data.farm == null) return false;
        var held = farmer.getMainHandStack();
        if (data.recoveryCore.equals(GuardianCores.id(held))) return false; // The online soul drives player recovery.
        var post = GolemCoreItem.post(held, (ServerWorld)farmer.getWorld());
        if (post == null || !post.body().equals(data.recoveryCore)) { data.recoveryCore = null; return false; }
        return data.farm.equals(post.farm()) && new FarmCoreRecovery(farmer, null, null, post.farm(), null, post).start();
    }
    private boolean matches(ItemStack stack) {
        return player != null ? identity.equals(GuardianCores.id(stack)) : post.equals(GolemCoreItem.post(stack, world));
    }
    private boolean pickUp(ItemEntity drop) {
        if (drop != source || !farmer.isAlive() || farmer.isRemoved() || farmer.getWorld() != world || farmer.getCustomer() != null
                || !farm.equals(FarmStorage.data(farmer).farm) || !matches(drop.getStack()) || !FarmCoreBearer.takeDrop(farmer, drop)) return false;
        FarmStorage.data(farmer).recoveryCore = identity;
        if (player != null) {
            var core = GuardianCores.record(player);
            core.rescuer = farmer.getUuid(); core.farmReturnByPlayer = false; core.traderTicks = 0;
        }
        source = null; return true;
    }
    private void step() {
        if (!farmer.isAlive() || farmer.isRemoved() || farmer.getWorld() != world || farmer.getCustomer() != null
                || !farm.equals(FarmStorage.data(farmer).farm)) { finish(); return; }
        if (source != null) {
            if (!source.isAlive() || source.getWorld() != world || !farm.contains(source.getBlockPos())
                    || !matches(source.getStack()) || !farmer.getMainHandStack().isEmpty()) { finish(); return; }
            if (farmer.squaredDistanceTo(source) > 4) {
                if (player == null) VillagerWork.walk(farmer, source.getPos(), .85, true);
                else VillagerWork.walk(farmer, source.getPos(), 1.25, VillagerWork.Recovery.NONE);
                return;
            }
            if (!pickUp(source)) { finish(); return; }
        }
        if (!matches(farmer.getMainHandStack()) || !identity.equals(FarmStorage.data(farmer).recoveryCore)) { finish(); return; }
        if (player == null) guard();
        else if (player.getServerWorld() == world) drake(GuardianCores.record(player));
    }
    private boolean workAt(UUID job, Vec3d at, boolean carve) {
        var worker = carve && preparer != null ? preparer : farmer;
        var station = VillagerWork.safeStation(worker, at.add(1.8,0,0));
        if (station == null || !VillagerWork.walk(worker, station, .85,
                player == null ? VillagerWork.Recovery.DISTANT : VillagerWork.Recovery.NONE)) { gesture = 0; return false; }
        if (!job.equals(workingOn)) { workingOn = job; gesture = 0; }
        if (carve) {
            worker.getLookControl().lookAt(at); ++gesture;
            if (gesture % 10 == 0) {
                worker.swingHand(Hand.OFF_HAND);
                world.playSound(null, at.x, at.y, at.z, SoundEvents.BLOCK_STONE_HIT, SoundCategory.BLOCKS, 1, .8f);
            }
            return gesture >= 40;
        }
        return GuardianRecovery.insertGesture(farmer, at, ++gesture);
    }
    private void guard() {
        var held = farmer.getMainHandStack();
        if (world.getEntity(post.body()) instanceof GuardianShellEntity body && body.isAlive()) {
            if (!farm.equals(body.farm()) || !body.core.isEmpty() || !farm.pursuitRange(body.getPos())) return;
            if (workAt(body.getUuid(), body.getPos(), false) && body.insertCore(held)) complete();
            return;
        }
        var key = GlobalPos.create(world.getRegistryKey(), post.home());
        if (!post.body().equals(FarmConversionState.get(world.getServer()).brokenGuards.get(key))
                || !world.isChunkLoaded(post.home()) || !(world.getBlockEntity(post.home()) instanceof GuardianOffering offering)
                || !GuardianPedestal.intact(world, post.home())) return;
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        var spare = world.getEntitiesByClass(GuardianShellEntity.class, farm.area(), body -> body.isAlive() && !body.drake()
                && !body.resident() && body.formerOwner == null && body.work() == 0 && body.core.isEmpty()
                && !body.hasVehicle() && !body.hasPassengers() && (jobs.owner(body.getUuid()) == null || owns(body.getUuid())))
                .stream().min(Comparator.comparingDouble(body -> body.squaredDistanceTo(GuardianPedestal.position(post.home())))).orElse(null);
        if (spare != null && !reserve(jobs, List.of(spare.getUuid()))) return;
        if (workAt(GuardianPedestal.reservation(world, post.home()), GuardianPedestal.position(post.home()), spare == null)
                && offering.restoreFarmGuard(world, post, spare, held, this)) complete();
    }
    private void drake(GuardianWorldState.Core core) {
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        var body = core.farmVessel != null && world.getEntity(core.farmVessel) instanceof GuardianShellEntity shell ? shell : null;
        if (body == null && core.farmVessel == null && !core.farmVesselBroken && DrakeGolem.is(player)) {
            body = world.getEntitiesByClass(GuardianShellEntity.class, farm.area(), shell -> player.getUuid().equals(shell.formerOwner)
                    && FarmStalls.emptyModel(shell)).stream().findFirst().orElse(null);
            if (body != null) core.farmVessel = body.getUuid();
        }
        if (body != null && !reserve(jobs, List.of(body.getUuid()))) return;
        if (home == null) {
            var existing = body == null ? null : DrakePedestal.beneath(body);
            if (existing != null && FarmStalls.vacant(player, farm, existing, this)) home = existing;
            if (home == null && core.farmVessel == null) {
                var spare = FarmStalls.spareModel(player, farm, farmer, this);
                if (spare != null) home = spare.home();
            }
            if (home == null) home = FarmStalls.available(player, farm, this).stream().findFirst().orElse(null);
            if (home == null) {
                var barn = FarmStalls.home(world, farm, 0);
                VillagerWork.walk(farmer, Vec3d.ofBottomCenter(barn).add(0,0,4), 1.1, VillagerWork.Recovery.NONE);
                return;
            }
        }
        if (!world.isChunkLoaded(home)) {
            VillagerWork.walk(farmer, Vec3d.ofBottomCenter(home), 1.1, VillagerWork.Recovery.NONE);
            return;
        }
        if (!DrakePedestal.intact(world, home) || !reserve(jobs, List.of(GuardianPedestal.reservation(world, home)))) {
            if (stall == null) { releaseParticipant(GuardianPedestal.reservation(world, home)); home = null; }
            return;
        }
        boolean bearerReady = besidePedestal(farmer, home, true);
        if (!assignPreparer(core)) return;
        if (core.farmCrate != null && unpack(core, home)) return;
        if (body == null && core.farmVessel != null && !core.farmVesselBroken) return; // Unloaded or privately packed.
        if (body == null || !FarmStalls.emptyModel(body) || !farm.contains(body.getBlockPos())) {
            body = replacement(core, home);
            if (body == null) return;
        }
        if (!reserve(jobs, List.of(body.getUuid()))) return;
        if (!atStall(body, home)) {
            if (preparer.squaredDistanceTo(body) > 9 || !preparer.canSee(body)) {
                VillagerWork.walk(preparer, body.getPos(), 1.1, VillagerWork.Recovery.NONE); return;
            }
            if (!FarmStorage.packBody(preparer, body)) return;
            core.farmCrate = StatueCrates.id(preparer.getOffHandStack()); GuardianWorldState.get(world.getServer()).markDirty();
            return;
        }
        if (!besidePedestal(preparer, home, false) || !bearerReady || !farmer.canSee(body)
                || !FarmStalls.vacant(player, farm, home, this) || !GuardianEquipment.hasSlots(player)) {
            gesture = 0; return;
        }
        if (!body.getUuid().equals(workingOn)) {
            workingOn = body.getUuid(); gesture = 0;
            preparer.getLookControl().lookAt(body); preparer.swingHand(Hand.OFF_HAND);
        }
        boolean replacement = core.farmReplacement;
        if (GuardianRecovery.insertGesture(farmer, body.getPos(), ++gesture)
                && GuardianCores.occupy(player, body, farmer.getMainHandStack())) {
            complete();
            if (stall == null) FarmVolunteers.houseRecoveredGolem(player, farmer, home);
            else if (replacement) FarmEquipment.fit(player, farm, FarmStorage.data(farmer)::take);
            FarmText.chat(player, "core_recovered");
        }
    }
    private boolean besidePedestal(VillagerEntity worker, BlockPos home, boolean carryingCore) {
        var slab = world.getBlockState(home);
        var facing = slab.get(DrakePedestal.FACING);
        var at = DrakePedestal.position(home, slab).add(Vec3d.of(facing.getVector()).multiply(3))
                .add(Vec3d.of(facing.rotateYClockwise().getVector()).multiply(carryingCore ? 1 : -1));
        var room = DrakePedestal.clearance(home, slab);
        var station = VillagerWork.safeStation(worker, at, box -> !room.intersects(box));
        for (var gate : FarmStalls.exitGates(world, home)) VillagerWork.openGate(worker, gate);
        return station != null && VillagerWork.walk(worker, station, 1.1, VillagerWork.Recovery.NONE)
                && !room.intersects(worker.getBoundingBox());
    }
    private boolean assignPreparer(GuardianWorldState.Core core) {
        if (preparer != null) {
            if (preparer.isAlive() && !preparer.isRemoved() && preparer.getCustomer() == null
                    && preparer.getWorld() == world && farm.equals(FarmStorage.data(preparer).farm)) return true;
            finish(); return false;
        }
        var crate = StatueWorldState.get(world.getServer()).get(core.farmCrate);
        var holder = crate == null || crate.holder == null || !world.getRegistryKey().equals(crate.world)
                ? null : world.getEntity(crate.holder);
        if (crate != null && (holder == null || holder instanceof net.minecraft.entity.player.PlayerEntity)) return false;
        VillagerEntity worker;
        if (holder instanceof VillagerEntity carrier && carrier != farmer) {
            if (!carrier.isAlive() || carrier.getCustomer() != null || !farm.equals(FarmStorage.data(carrier).farm)
                    || !core.farmCrate.equals(StatueCrates.id(carrier.getOffHandStack()))) return false;
            worker = carrier;
        } else worker = available(world, farm, DrakePedestal.position(home, world.getBlockState(home)), Duty.PREPARE_BODY);
        if (worker == null) return false;
        FarmStorage.data(worker).maintenance.stop();
        if (!reserve(DrakeOutpostOwnership.get(world.getServer()).assignments(), List.of(worker.getUuid()))) return false;
        preparer = worker; FarmStorage.data(worker).recovery = this;
        if (worker.isSleeping()) worker.wakeUp();
        VillagerWork.markWorker(worker);
        return true;
    }
    private boolean atStall(GuardianShellEntity body, BlockPos home) {
        return DrakePedestal.intact(world, home) && body.squaredDistanceTo(DrakePedestal.position(home, world.getBlockState(home))) < 1;
    }
    private GuardianShellEntity replacement(GuardianWorldState.Core core, BlockPos home) {
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        if (!world.isChunkLoaded(home) || !DrakePedestal.intact(world, home) || !reserve(jobs, List.of(GuardianPedestal.reservation(world, home)))) return null;
        var spare = FarmStalls.spareModel(player, farm, preparer, this);
        GuardianShellEntity body;
        if (spare != null) {
            body = spare.shell();
            if (!reserve(jobs, List.of(body.getUuid()))) return null;
        } else {
            if ((stall != null && !core.farmVesselBroken) || !FarmStalls.vacant(player, farm, home, this)
                    || !FarmChamber.available(player, farm, this) || !FarmChamber.clear(world, farm)) return null;
            var bench = GuardianPedestal.reservation(world, farm.at(FarmChamber.CENTER));
            if (!reserve(jobs, List.of(bench)) || !workAt(bench, FarmChamber.center(farm), true)) return null;
            body = GuardianCores.SHELL.create(world); if (body == null) return null;
            body.prepareDrakeModel(home, world.getBlockState(home));
            body.setPosition(FarmChamber.center(farm));
            if (!world.isSpaceEmpty(body) || !world.spawnEntity(body)) return null;
            releaseParticipant(bench);
        }
        body.formerOwner = player.getUuid(); core.farmVessel = body.getUuid();
        core.farmReplacement = true; core.farmVesselBroken = false;
        GuardianWorldState.get(world.getServer()).markDirty(); return body;
    }
    /** Resume the same physical crate after unload, a dropped crate or an older single-farmer handoff. */
    private boolean unpack(GuardianWorldState.Core core, BlockPos home) {
        var occupant = StatueWorldState.get(world.getServer()).get(core.farmCrate);
        if (occupant == null) { core.farmCrate = null; return false; } // Manually unpacked or destroyed.
        if (!core.farmCrate.equals(StatueCrates.id(preparer.getOffHandStack()))) {
            if (!FarmStorage.canCarryBody(preparer) || occupant.holder == null || !world.getRegistryKey().equals(occupant.world)) return true;
            var holder = world.getEntity(occupant.holder);
            ItemStack crate;
            if (holder == farmer && core.farmCrate.equals(StatueCrates.id(farmer.getOffHandStack()))) {
                if (preparer.squaredDistanceTo(farmer) > 4) { VillagerWork.walk(preparer, farmer.getPos(), 1.1, VillagerWork.Recovery.NONE); return true; }
                crate = farmer.getOffHandStack(); farmer.equipStack(EquipmentSlot.OFFHAND, preparer.getOffHandStack());
            } else if (holder instanceof ItemEntity item && item.isAlive() && core.farmCrate.equals(StatueCrates.id(item.getStack()))
                    && farm.contains(item.getBlockPos())) {
                if (preparer.squaredDistanceTo(item) > 4) { VillagerWork.walk(preparer, item.getPos(), 1.1, VillagerWork.Recovery.NONE); return true; }
                crate = item.getStack(); item.setStack(preparer.getOffHandStack()); if (item.getStack().isEmpty()) item.discard();
            } else return true;
            preparer.equipStack(EquipmentSlot.OFFHAND, crate); preparer.setEquipmentDropChance(EquipmentSlot.OFFHAND, 2);
            StatueCrates.observe(crate, preparer);
        }
        if (FarmStalls.vacant(player, farm, home, this) && besidePedestal(preparer, home, false)
                && StatueCrates.placeShell(preparer, core.farmVessel, home)) {
            core.farmCrate = null; preparer.swingHand(Hand.OFF_HAND); GuardianWorldState.get(world.getServer()).markDirty();
        }
        return true;
    }
    public static void bodyBroken(GuardianShellEntity body) {
        var world = (ServerWorld)body.getWorld();
        if (body.formerOwner != null) vesselBroken(world.getServer(), body.getUuid());
        var post = body.farmPost();
        if (post != null) guardBroken(world.getServer(), post, body.getUuid(), body.farm());
    }
    private static void guardBroken(MinecraftServer server, GlobalPos post, UUID id, FarmSite farm) {
        var state = FarmConversionState.get(server); state.brokenGuards.put(post, id); state.markDirty();
        FarmCommunity.guardDied(server, post, farm);
    }
    public static void packedBodyBroken(MinecraftServer server, StatueWorldState.Occupant occupant) {
        if (occupant.body.containsUuid("FormerOwner")) vesselBroken(server, occupant.entity);
        if (!occupant.body.contains("FarmOrigin") || !occupant.body.contains("VillageHome") || !occupant.body.contains("FarmPostWorld")) return;
        var dimension = net.minecraft.util.Identifier.tryParse(occupant.body.getString("FarmPostWorld"));
        if (dimension != null) guardBroken(server, GlobalPos.create(net.minecraft.registry.RegistryKey.of(
                net.minecraft.registry.RegistryKeys.WORLD, dimension), BlockPos.fromLong(occupant.body.getLong("VillageHome"))), occupant.entity,
                new FarmSite(BlockPos.fromLong(occupant.body.getLong("FarmOrigin"))));
    }
    public static void vesselBroken(MinecraftServer server, UUID body) {
        var state = GuardianWorldState.get(server);
        for (var core : state.cores.values()) if (body.equals(core.farmVessel)) {
            core.farmVessel = null; core.farmCrate = null; core.farmVesselBroken = true; state.markDirty();
        }
    }
    private void complete() {
        farmer.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        FarmStorage.data(farmer).recoveryCore = null; finish();
    }
    @Override protected void releaseParticipants() {
        if (preparer != null && FarmStorage.data(preparer).recovery == this) {
            FarmStorage.data(preparer).recovery = null;
            VillagerWork.releaseWorker(preparer);
        }
        var data = FarmStorage.data(farmer);
        if (data.recovery == this) {
            data.recovery = null;
            if (!matches(farmer.getMainHandStack())) data.recoveryCore = null;
            VillagerWork.releaseWorker(farmer);
        }
    }
}
