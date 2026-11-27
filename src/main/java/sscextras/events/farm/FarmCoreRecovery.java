package sscextras.events.farm;

import java.util.Comparator;
import java.util.List;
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
import sscextras.items.golem.GolemCoreItem;
import sscextras.items.statue.StatueCrates;
import sscextras.items.statue.StatueWorldState;
import sscextras.structures.farm.*;

/** One resident carries one actual dropped core. A saved handoff can resume from that resident's hand. */
public final class FarmCoreRecovery extends AssignedNpcEvent {
    private final VillagerEntity farmer;
    private final ServerWorld world;
    private final FarmSite farm;
    private final UUID identity;
    private final ServerPlayerEntity player;
    private final FarmStalls.Claim stall;
    private final GolemCoreItem.Post post;
    private ItemEntity source;
    private UUID workingOn;
    private int gesture;
    private double pickupDistance = Double.MAX_VALUE;

    private FarmCoreRecovery(VillagerEntity farmer, ItemEntity drop, ServerPlayerEntity player, FarmStalls.Claim stall, GolemCoreItem.Post post) {
        this.farmer = farmer; this.world = (ServerWorld)farmer.getWorld(); this.source = drop;
        this.player = player; this.stall = stall; this.post = post;
        farm = stall == null ? post.farm() : stall.farm();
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
    public static void suspend(ServerPlayerEntity player) {
        var event = run(player); if (event != null) event.finish();
    }
    private static VillagerEntity available(ServerWorld world, FarmSite farm, int stall, Vec3d near) {
        var workers = FarmConversions.residents(world, farm);
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        workers.removeIf(v -> jobs.owner(v.getUuid()) != null || v.isAiDisabled() || v.getTarget() != null
                || v.hasVehicle() || !v.getMainHandStack().isEmpty() || !FarmStorage.canCarryBody(v)
                || v.getCommandTags().contains("ssc_extras_guardian_worker"));
        return FarmResidentPatrol.attendant(workers, stall, near);
    }
    private boolean start() {
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        var duty = player == null ? GuardianPedestal.reservation(world, post.home()) : player.getUuid();
        if (!reserve(jobs, List.of(identity, duty, farmer.getUuid()))) return false;
        FarmStorage.data(farmer).recovery = this; farmer.wakeUp();
        farmer.addCommandTag("ssc_extras_guardian_worker"); resume(); return true;
    }
    public static void recover(ServerPlayerEntity player, GuardianWorldState.Core core, FarmStalls.Claim stall, ItemEntity drop, VillagerEntity bearer) {
        var world = player.getServer().getWorld(stall.world());
        if (world == null) return;
        var event = run(player);
        if (event != null && (!stall.equals(event.stall) || drop != null && event.source != drop
                || bearer != null && event.farmer != bearer)) { event.finish(); event = null; }
        if (drop != null && GuardianRecovery.traderDue(core, drop)) {
            var home = FarmStalls.home(world, stall.farm(), stall.stall());
            world.getChunk(home);
            if (event == null) {
                var recipient = available(world, stall.farm(), stall.stall(), Vec3d.ofCenter(home));
                if (recipient != null) {
                    var handoff = new FarmCoreRecovery(recipient, drop, player, stall, null);
                    if (handoff.start()) event = handoff;
                }
            }
            if (event != null && event.pickUp(drop)) {
                GuardianRecovery.returned(player, core);
                FarmText.chat(player, "core_returned_handler");
                event.step(); return;
            }
            if (DrakePedestal.intact(world, home)) {
                var at = DrakePedestal.position(home, world.getBlockState(home));
                if (drop.getWorld() != world || drop.squaredDistanceTo(at) > 4) {
                    var arrived = GuardianRecovery.returnDrop(drop, world, at);
                    if (arrived != null) {
                        if (event != null) { event.finish(); event = null; }
                        drop = arrived; GuardianRecovery.returned(player, core);
                        FarmText.chat(player, "core_returned", stall.stall() + 1);
                    }
                } else core.traderReturned = true;
            }
        }
        if (event == null) {
            if (drop != null && (drop.age % 20 != 0 || drop.getWorld() != world || !stall.farm().contains(drop.getBlockPos()))) return;
            var worker = drop == null ? bearer : available(world, stall.farm(), stall.stall(), drop.getPos());
            if (worker == null || worker.getWorld() != world || !stall.farm().equals(FarmStorage.data(worker).farm)
                    || drop == null && !core.id.equals(FarmStorage.data(worker).recoveryCore)) return;
            event = new FarmCoreRecovery(worker, drop, player, stall, null);
            if (!event.start()) return;
        }
        event.step();
    }
    public static void offeredGuard(ItemEntity drop) {
        if (!(drop.getWorld() instanceof ServerWorld world) || !drop.isAlive()) return;
        var post = GolemCoreItem.post(drop.getStack(), world);
        if (post == null || !post.farm().contains(drop.getBlockPos())) return;
        drop.setNeverDespawn();
        if (DrakeOutpostOwnership.get(world.getServer()).assignments().owner(post.body()) != null) return;
        var farmer = available(world, post.farm(), -1, drop.getPos());
        if (farmer != null) new FarmCoreRecovery(farmer, drop, null, null, post).start();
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
        return data.farm.equals(post.farm()) && new FarmCoreRecovery(farmer, null, null, null, post).start();
    }
    private boolean matches(ItemStack stack) {
        return player != null ? identity.equals(GuardianCores.id(stack)) : post.equals(GolemCoreItem.post(stack, world));
    }
    private boolean pickUp(ItemEntity drop) {
        if (drop != source || !farmer.isAlive() || farmer.isRemoved() || farmer.getWorld() != world || farmer.getCustomer() != null
                || !farm.equals(FarmStorage.data(farmer).farm) || !matches(drop.getStack()) || !FarmCoreBearer.takeDrop(farmer, drop)) return false;
        FarmStorage.data(farmer).recoveryCore = identity;
        if (player != null) GuardianCores.record(player).rescuer = farmer.getUuid();
        source = null; return true;
    }
    private void step() {
        if (!farmer.isAlive() || farmer.isRemoved() || farmer.getWorld() != world || farmer.getCustomer() != null
                || !farm.equals(FarmStorage.data(farmer).farm)) { finish(); return; }
        if (source != null) {
            if (!source.isAlive() || source.getWorld() != world || !farm.contains(source.getBlockPos())
                    || !matches(source.getStack()) || !farmer.getMainHandStack().isEmpty()) { finish(); return; }
            double distance = farmer.distanceTo(source);
            if (player != null && distance < pickupDistance - .5) {
                pickupDistance = distance; GuardianCores.record(player).traderTicks = 0;
            }
            if (distance > 2) { VillagerWork.walk(farmer, source.getPos(), .85, true); return; }
            if (!pickUp(source)) { finish(); return; }
        }
        if (!matches(farmer.getMainHandStack()) || !identity.equals(FarmStorage.data(farmer).recoveryCore)) { finish(); return; }
        if (player == null) guard();
        else if (player.getServerWorld() == world) drake(GuardianCores.record(player));
    }
    private boolean workAt(UUID job, Vec3d at, boolean carve) {
        if (!job.equals(workingOn)) { workingOn = job; gesture = 0; }
        var station = VillagerWork.safeStation(farmer, at.add(1.8,0,0));
        if (station == null || !VillagerWork.walk(farmer, station, .85, true)) { gesture = 0; return false; }
        if (carve) {
            farmer.getLookControl().lookAt(at); ++gesture;
            if (gesture % 10 == 0) {
                farmer.swingHand(Hand.OFF_HAND);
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
            if (workAt(body.getUuid(), body.getPos(), false) && body.installFarmCore(held)) complete();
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
        var home = FarmStalls.home(world, farm, stall.stall());
        if (core.farmCrate != null && unpack(core, home)) return;
        var entity = core.farmVessel == null ? null : world.getEntity(core.farmVessel);
        var body = entity instanceof GuardianShellEntity shell ? shell : null;
        if (body == null && core.farmVessel == null && !core.farmVesselBroken) {
            body = world.getEntitiesByClass(GuardianShellEntity.class, farm.area(), shell -> player.getUuid().equals(shell.formerOwner)
                    && FarmStalls.emptyModel(shell)).stream().findFirst().orElse(null);
            if (body != null) core.farmVessel = body.getUuid();
        }
        if (body == null && core.farmVessel != null && !core.farmVesselBroken) return; // Unloaded or privately packed.
        if (body == null || !FarmStalls.emptyModel(body) || !farm.contains(body.getBlockPos())) {
            body = replacement(core, home);
            if (body == null) return;
        }
        if (!reserve(DrakeOutpostOwnership.get(world.getServer()).assignments(), List.of(body.getUuid()))) return;
        if (core.farmReplacement && !atStall(body, home)) {
            if (farmer.squaredDistanceTo(body) > 9 || !farmer.canSee(body)) { VillagerWork.walk(farmer, body.getPos(), .85, true); return; }
            if (!FarmStorage.packBody(farmer, body)) return;
            core.farmCrate = StatueCrates.id(farmer.getOffHandStack()); GuardianWorldState.get(world.getServer()).markDirty();
            return;
        }
        boolean refit = core.farmReplacement;
        if (workAt(body.getUuid(), body.getPos(), false) && GuardianCores.occupy(player, body, farmer.getMainHandStack())) {
            if (refit) FarmEquipment.fit(player, farm, FarmStorage.data(farmer)::take);
            FarmText.chat(player, "core_recovered"); complete();
        }
    }
    private boolean atStall(GuardianShellEntity body, BlockPos home) {
        return DrakePedestal.intact(world, home) && body.squaredDistanceTo(DrakePedestal.position(home, world.getBlockState(home))) < 1;
    }
    private GuardianShellEntity replacement(GuardianWorldState.Core core, BlockPos home) {
        var jobs = DrakeOutpostOwnership.get(world.getServer()).assignments();
        if (!world.isChunkLoaded(home) || !DrakePedestal.intact(world, home) || !reserve(jobs, List.of(GuardianPedestal.reservation(world, home)))) return null;
        var spare = FarmStalls.spareModel(player, farm, farmer, this);
        GuardianShellEntity body;
        if (spare != null) {
            body = spare.shell();
            if (!reserve(jobs, List.of(body.getUuid()))) return null;
        } else {
            if (!core.farmVesselBroken || !FarmStalls.vacant(player, farm, home, this)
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
    /** A replacement stays in the real offhand crate until the assigned slab can accept that exact body. */
    private boolean unpack(GuardianWorldState.Core core, BlockPos home) {
        var occupant = StatueWorldState.get(world.getServer()).get(core.farmCrate);
        if (occupant == null) { core.farmCrate = null; return false; } // Manually unpacked or destroyed.
        if (!core.farmCrate.equals(StatueCrates.id(farmer.getOffHandStack()))) {
            if (!farmer.getOffHandStack().isEmpty() || occupant.holder == null || !world.getRegistryKey().equals(occupant.world)
                    || !(world.getEntity(occupant.holder) instanceof ItemEntity item) || !item.isAlive()
                    || !core.farmCrate.equals(StatueCrates.id(item.getStack())) || !farm.contains(item.getBlockPos())) return true;
            if (farmer.squaredDistanceTo(item) > 4) { VillagerWork.walk(farmer, item.getPos(), .85, true); return true; }
            var crate = item.getStack(); item.setStack(ItemStack.EMPTY); item.discard();
            farmer.equipStack(EquipmentSlot.OFFHAND, crate); farmer.setEquipmentDropChance(EquipmentSlot.OFFHAND, 2);
        }
        if (!world.isChunkLoaded(home) || !FarmStalls.vacant(player, farm, home, this)) return true;
        var slab = world.getBlockState(home); var room = DrakePedestal.clearance(home, slab);
        var station = VillagerWork.safeStation(farmer, DrakePedestal.position(home, slab).add(Vec3d.of(slab.get(DrakePedestal.FACING).getVector()).multiply(3)),
                box -> !room.intersects(box));
        if (station != null && VillagerWork.walk(farmer, station, .85, true) && StatueCrates.placeShell(farmer, core.farmVessel, home)) {
            core.farmCrate = null; farmer.swingHand(Hand.OFF_HAND); GuardianWorldState.get(world.getServer()).markDirty();
        }
        return true;
    }
    public static void bodyBroken(GuardianShellEntity body) {
        var world = (ServerWorld)body.getWorld();
        if (body.formerOwner != null) vesselBroken(world.getServer(), body.getUuid());
        var post = body.farmPost();
        if (post != null) guardBroken(world.getServer(), post, body.getUuid());
    }
    private static void guardBroken(MinecraftServer server, GlobalPos post, UUID id) {
        var state = FarmConversionState.get(server); state.brokenGuards.put(post, id); state.markDirty();
    }
    public static void packedBodyBroken(MinecraftServer server, StatueWorldState.Occupant occupant) {
        if (occupant.body.containsUuid("FormerOwner")) vesselBroken(server, occupant.entity);
        if (!occupant.body.contains("FarmOrigin") || !occupant.body.contains("VillageHome") || !occupant.body.contains("FarmPostWorld")) return;
        var dimension = net.minecraft.util.Identifier.tryParse(occupant.body.getString("FarmPostWorld"));
        if (dimension != null) guardBroken(server, GlobalPos.create(net.minecraft.registry.RegistryKey.of(
                net.minecraft.registry.RegistryKeys.WORLD, dimension), BlockPos.fromLong(occupant.body.getLong("VillageHome"))), occupant.entity);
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
        var data = FarmStorage.data(farmer);
        if (data.recovery == this) {
            data.recovery = null;
            if (!matches(farmer.getMainHandStack())) data.recoveryCore = null;
            VillagerWork.releaseWorker(farmer);
        }
    }
}
