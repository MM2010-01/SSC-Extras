package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.*;
import sscextras.entities.golem.*;
import sscextras.entities.guardian.*;
import sscextras.entities.petrification.Petrification;
import sscextras.entities.player.*;
import sscextras.events.rituals.*;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.events.guardian.GuardianRitual;
import sscextras.items.farm.FarmEquipment;
import sscextras.structures.farm.FarmChamber;
import sscextras.structures.farm.FarmStalls;

/** The Farm's three-villager ritual, driven by actual chamber, body and core state. */
public final class FarmGolemRitual extends AbstractRitual<FarmGolemRitual> {
    private static final Identifier ESCORT = DrakeGolem.id("farm_escort");
    private static final List<RitualStage<FarmGolemRitual>> STAGES = List.of(
            RitualStage.afterAndWhen("escort", 1, r -> r.atChamber(), r -> r.arrive()),
            RitualStage.afterAndWhen("petrify", 40, r -> Petrification.stone(r.player), r -> true),
            RitualStage.afterAndWhen("drain", 20, r -> FarmChamber.clear(r.world, r.data.farm), r -> true),
            RitualStage.afterAndWhen("extract", 100, r -> Petrification.stone(r.player)
                    && FarmChamber.clear(r.world, r.data.farm), FarmGolemRitual::extract),
            RitualStage.afterAndWhen("carve", 240, r -> r.coreReady(), FarmGolemRitual::finishCarving),
            RitualStage.afterAndWhen("activate", 60, r -> r.data.activated || r.coreReady(), FarmGolemRitual::activate),
            RitualStage.afterAndWhen("release", 40, r -> true, r -> {
                if (!FarmStalls.assign(r.player, r.data.farm)) FarmConversions.hint(r.player, "awaiting_stall");
                FarmConversions.hint(r.player, "activated"); return true;
            }));
    private final ServerPlayerEntity player;
    private final ServerWorld world;
    private final FarmConversionState.Admission data;
    private final List<VillagerEntity> workers = new ArrayList<>();
    private final Set<UUID> stalledGuides = new HashSet<>();
    private PlayerControl.Handle control;
    private final FarmMeal meal = new FarmMeal();
    private sscextras.events.LeashEscortEvent escort;
    private String announced = "";
    private boolean failed, leftPen, trainingSetCollected;
    private int entranceStep, preparationTicks;
    private BlockPos departurePedestal;

    public FarmGolemRitual(ServerPlayerEntity player, FarmConversionState.Admission data) {
        super(STAGES, data.ritual); this.player = player; this.data = data; world = player.getServerWorld();
    }
    public void tick() {
        if (status() == Status.FINISHED) return;
        String phase = stages.current().id();
        boolean assigned = assignWorkers();
        boolean ready = (assigned || phase.equals("escort") && !workers.isEmpty()) && FarmChamber.intact(world, data.farm);
        if (ready) {
            resume();
            if (!phase.equals(announced)) {
                announced = phase;
                if (!phase.equals("escort") || !atChamber()) FarmConversions.hint(player, phase);
            }
            if (phase.equals("escort")) {
                boolean gathered = assigned && leverStations();
                ready = guide() && gathered && station(workers.get(0), FarmChamber.GUIDE);
            }
            else {
                RitualView.begin(player, this);
                holdBody();
                if ((phase.equals("drain") || phase.equals("extract") || phase.equals("carve") && data.body == null)
                        && !Petrification.stone(player)) {
                    data.ritual = new RitualProgress(); FarmConversionState.get(player.getServer()).markDirty();
                    finish(); return;
                }
                if (phase.equals("carve") && data.body != null && body() == null
                        || phase.equals("activate") && !data.activated && body() == null) ready = false;
                if (ready) ready = present(phase);
            }
        }
        if (!ready) pause();
        var result = stages.tick(this, 1, ready);
        FarmConversionState.get(player.getServer()).markDirty();
        if (failed || result == RitualStageRunner.Result.CANCELLED) {
            FarmConversions.hint(player, "interrupted"); finish();
        } else if (result == RitualStageRunner.Result.COMPLETE) finish();
    }
    boolean assignWorkers() {
        var table = DrakeOutpostOwnership.get(player.getServer()).assignments();
        var chamber = GuardianPedestal.reservation(world, data.farm.at(FarmChamber.CENTER));
        if (!owns(chamber) && stages.current().id().equals("escort") && !FarmChamber.available(player, data.farm, this)
                || !reserve(table, List.of(player.getUuid(), chamber))) return false;
        var guide = workers.isEmpty() ? null : workers.get(0);
        boolean stalled = guide != null && escort == null && stages.current().id().equals("escort")
                && VillagerWork.stalled(guide) && !atChamber();
        if (!stalled && workers.size() == 3 && workers.stream().allMatch(this::onDuty)) return true;

        var next = new ArrayList<VillagerEntity>(3);
        if (stalled) stalledGuides.add(guide.getUuid());
        else if (guide != null && onDuty(guide)) {
            for (var worker : workers) if (onDuty(worker)) next.add(worker);
        }
        var candidates = FarmConversions.residents(world, data.farm);
        candidates.sort(Comparator.comparingDouble(player::squaredDistanceTo));
        if (next.isEmpty() && !stalledGuides.isEmpty())
            candidates.sort(Comparator.comparing(v -> stalledGuides.contains(v.getUuid())));
        for (var candidate : candidates) {
            if (next.size() == 3) break;
            if (next.contains(candidate) || !canAttend(candidate, player) || !reserve(table, List.of(candidate.getUuid()))) continue;
            if (next.isEmpty() && stalledGuides.contains(candidate.getUuid())) stalledGuides.clear();
            VillagerWork.stopWalking(candidate);
            VillagerWork.markWorker(candidate);
            if (candidate.isSleeping()) candidate.wakeUp();
            next.add(candidate);
        }
        if (guide != null && (next.isEmpty() || next.get(0) != guide) && stages.current().id().equals("escort")) {
            stopEscort();
            meal.cancel();
            if (owns(guide.getUuid())) VillagerWork.clearProp(guide);
            entranceStep = preparationTicks = 0;
        }
        for (var former : workers) if (!next.contains(former) && owns(former.getUuid())) {
            VillagerWork.releaseWorker(former);
            releaseParticipant(former.getUuid());
        }
        workers.clear();
        workers.addAll(next);
        data.attendants.clear();
        for (var worker : workers) data.attendants.add(worker.getUuid());
        return workers.size() == 3;
    }
    private boolean onDuty(VillagerEntity villager) {
        return owns(villager.getUuid()) && villager.isAlive() && !villager.isRemoved() && villager.getWorld() == world
                && villager.getCustomer() == null && FarmStorage.isFarmer(villager) && data.farm.equals(FarmStorage.data(villager).farm)
                && data.farm.contains(villager.getBlockPos()) && canAttend(villager, player);
    }
    static boolean canAttend(VillagerEntity villager, ServerPlayerEntity player) {
        return !villager.hasVehicle() && !villager.hasPassengers() && player.getServerWorld().shouldTickEntity(villager.getBlockPos())
                && handAvailable(villager, player);
    }
    static boolean handAvailable(VillagerEntity villager, ServerPlayerEntity player) {
        var id = GuardianCores.id(villager.getMainHandStack());
        return VillagerWork.canCarryProp(villager) || id != null && id.equals(RuneboundGuardian.state(player).coreId);
    }
    private boolean atChamber() { return FarmChamber.contains(player, data.farm); }
    private boolean guide() {
        FarmChamber.reset(world, data.farm); FarmChamber.gates(world, data.farm, true);
        if (!FarmChamber.clear(world, data.farm)) return false;
        var guide = workers.get(0);
        if (atChamber()) {
            if (!FarmChamber.tied(player, data.farm)) {
                // The native tether settles the drake on all fours before the guide approaches its head.
                stopEscort();
                if (!FarmChamber.tie(player, data.farm)) return false;
            }
            if (!data.confiscated || !trainingSetCollected) {
                if (entranceStep==0 && guide.squaredDistanceTo(FarmChamber.aisle(data.farm))<4) entranceStep=2;
                if (entranceStep<2) {
                    var approach=entranceStep==0?FarmChamber.entrance(data.farm):FarmChamber.aisle(data.farm);
                    // These are route waypoints, not working stations. Native navigation
                    // may finish just outside VillagerWork's tighter interaction radius.
                    if (guide.squaredDistanceTo(approach)<4
                            || VillagerWork.walk(guide,approach,.85,VillagerWork.Recovery.NONE)) entranceStep++;
                    return false;
                }
                if (!data.farm.approachTrainee(guide, player, .85)) { preparationTicks=0; return false; }
                if (!data.confiscated) {
                    if (++preparationTicks < 40) return false;
                    FarmStorage.confiscate(player, guide); data.confiscated=true;
                    FarmConversions.hint(player, "confiscated");
                }
                if (!collectTrainingSet(guide)) return false;
            }
            return meal.sizeForGolem(player, guide, data);
        }
        meal.cancel();
        VillagerWork.prop(guide, Items.LEAD);
        if (escort == null) {
            departurePedestal = DrakePedestal.beneath(player);
            if (departurePedestal != null) {
                var facing = world.getBlockState(departurePedestal).get(DrakePedestal.FACING);
                for (var gate : FarmStalls.exitGates(world, departurePedestal)) {
                    if (!world.getBlockState(gate).get(net.minecraft.block.FenceGateBlock.OPEN)
                            && !VillagerWork.openGate(guide, gate)) {
                        VillagerWork.walk(guide, Vec3d.ofBottomCenter(gate.offset(facing)), .85, true);
                        return false;
                    }
                }
            }
            if (!data.farm.approachTrainee(guide, player, .85)) return false;
            if (!collectTrainingSet(guide)) return false;
            if (FarmChamber.tied(player, data.farm)) {
                // A size change can put part of the tethered drake across the chamber edge.
                // Take its lead back in hand and guide its whole body inside again.
                FarmChamber.untie(player, data.farm);
                entranceStep = 0;
            }
            if (!sscextras.events.drakes.DrakeLeashing.attachEscort(player,guide,this)) return false;
            escort=sscextras.events.LeashEscortEvent.start(guide,player,FarmChamber.center(data.farm),this);
            if (escort==null) { sscextras.events.drakes.DrakeLeashing.detachEscort(player,this);return false; }
            stalledGuides.clear();
            leftPen = !FarmConversions.detained(player, data.farm);
            FarmConversions.hint(player,"escort_leashed");
        }
        if (departurePedestal != null) {
            var state = world.getBlockState(departurePedestal);
            if (DrakePedestal.isPedestal(state)) {
                var face = state.get(DrakePedestal.FACING);
                var center = DrakePedestal.position(departurePedestal, state);
                var forward = new Vec3d(face.getOffsetX(), 0, face.getOffsetZ());
                if (player.getPos().subtract(center).dotProduct(forward) < 3.5) {
                    if (!escort.move(center.add(forward.multiply(7)), .85, false)) failed = true;
                    return false;
                }
            }
            departurePedestal = null;
        }
        if (!leftPen) {
            var outside=data.farm.waitingApproach();
            var inside=outside.add(0,0,-4);
            if (player.getBoundingBox().minZ < outside.z-1.4 || guide.getZ()<outside.z-1.5) {
                boolean open=true;
                for(var gate:data.farm.waitingGates()) {
                    var state=world.getBlockState(gate);
                    if(state.getBlock() instanceof net.minecraft.block.FenceGateBlock && !state.get(net.minecraft.block.FenceGateBlock.OPEN))
                        open &= VillagerWork.openGate(guide,gate);
                }
                // Clear the follower's whole body with the ordinary three-block lead,
                // then let the guide step back within arm's reach to close the gates.
                if (!escort.move(open?outside.add(0,0,2):inside,.85,false)) failed=true;
                return false;
            }
            if (!data.farm.closeWaitingGates(guide)) {
                if (!escort.move(outside,.85,false)) failed=true;
                return false;
            }
            leftPen=true;
        }
        // Approach the authored south door before asking native navigation to enter the chamber.
        // A direct target inside lets partial paths terminate against the solid west/back walls.
        var route = List.of(FarmChamber.entrance(data.farm), FarmChamber.aisle(data.farm),
                FarmChamber.center(data.farm).add(0,0,-1.2));
        if (entranceStep < route.size() - 1 && guide.squaredDistanceTo(route.get(entranceStep)) < 1)
            entranceStep++;
        boolean moving = entranceStep == route.size()-1 && FarmChamber.contains(guide, data.farm)
                ? escort.approach(route.get(entranceStep),.85,false)
                : escort.move(route.get(entranceStep),.85,false);
        if (!moving) failed=true;
        return false;
    }

    private boolean collectTrainingSet(VillagerEntity guide) {
        if (!trainingSetCollected) trainingSetCollected = FarmTrainingEvent.removeTrainingSet(player, guide);
        return trainingSetCollected;
    }

    private boolean arrive() {
        FarmChamber.gates(world, data.farm, false);
        player.setVelocity(Vec3d.ZERO); player.setSprinting(false);
        RitualView.begin(player, this);
        return true;
    }
    private boolean station(VillagerEntity villager, BlockPos local) {
        return station(villager, local, box -> true);
    }
    private boolean station(VillagerEntity villager, BlockPos local, java.util.function.Predicate<Box> allowed) {
        var safe = VillagerWork.safeStation(villager, Vec3d.ofBottomCenter(data.farm.at(local)), allowed);
        if (safe == null) return false;
        boolean ready = VillagerWork.walk(villager, safe, .8, VillagerWork.Recovery.DISTANT, allowed);
        villager.getLookControl().lookAt(FarmChamber.center(data.farm).x, FarmChamber.center(data.farm).y + 1,
                FarmChamber.center(data.farm).z);
        return ready;
    }
    private boolean leverStation(int index) {
        var lever = data.farm.at(FarmChamber.LEVERS[index]);
        return station(workers.get(index + 1), FarmChamber.STATIONS[index], box -> FarmChamber.inLeverReach(lever, box));
    }
    private boolean leverStations() {
        boolean left = leverStation(0);
        boolean right = leverStation(1);
        return left && right;
    }
    private boolean present(String phase) {
        boolean ready = true;
        if (phase.equals("petrify") || phase.equals("drain")) {
            boolean gathered = leverStations();
            if (!station(workers.get(0), FarmChamber.GUIDE) || !gathered) return false;
            boolean filling = phase.equals("petrify");
            for (int i = 0; i < 2; i++)
                ready &= FarmChamber.lever(world, data.farm, i, filling, workers.get(i + 1));
            if (filling) {
                var effect = player.getStatusEffect(Petrification.EFFECT);
                int tier = effect == null ? 0 : Math.min(3, effect.getAmplifier() + 1);
                if (tier > data.petrificationHint) {
                    FarmConversions.hint(player, "stone_" + tier);
                    data.petrificationHint = tier;
                }
            }
            return ready;
        }
        FarmChamber.gates(world, data.farm, true);
        if (phase.equals("extract")) {
            var statue = Petrification.state(player);
            float facing = FarmChamber.CARVING_FACING.asRotation();
            if (Math.abs(MathHelper.wrapDegrees(facing - statue.bodyYaw)) > .01f) {
                var guide = workers.get(0);
                if (!data.farm.approachTrainee(guide, player, .85)) return false;
                guide.swingHand(Hand.MAIN_HAND);
                statue.face(facing);
            }
        }
        // Recovery owns the guide's route until the physical cube has been retrieved.
        if ((phase.equals("carve") || phase.equals("activate") && !data.activated) && !recoverCore()) return false;
        ready &= station(workers.get(0), FarmChamber.GUIDE);
        for (int i = 0; i < 2; i++) ready &= station(workers.get(i + 1), FarmChamber.CARVERS[i]);
        if (!ready) return false;
        var center = FarmChamber.center(data.farm);
        if (phase.equals("extract")) {
            VillagerWork.prop(workers.get(0), GuardianCores.INACTIVE_CORE);
            var soul = center.add(0,1,0).lerp(workers.get(0).getPos().add(0,1.2,0), data.ritual.elapsed() / 100.0);
            world.spawnParticles(ParticleTypes.SOUL, soul.x, soul.y, soul.z, 3, .1,.2,.1,.01);
        } else if (phase.equals("carve")) {
            for (int i = 1; i < 3; i++) {
                var carver = workers.get(i); VillagerWork.prop(carver, GuardianRitual.CHISEL);
                if (data.ritual.elapsed() % 12 == 0) carver.swingHand(Hand.MAIN_HAND);
            }
            if (data.ritual.elapsed() % 12 == 0) {
                sscextras.items.golem.GolemChiselItem.playStrike(world, center);
                world.spawnParticles(ParticleTypes.ENCHANT, center.x, center.y + 1, center.z, 8, .7,.6,.7,.1);
            }
        }
        return true;
    }
    private boolean extract() {
        FarmChamber.untie(player, data.farm);
        if (GuardianCores.record(player) != null) return recoverCore();
        return GuardianCores.sealPetrifiedDrake(player, core -> FarmCoreBearer.hold(workers.get(0), core));
    }
    private boolean finishCarving() {
        if (data.body != null) {
            var existing = body();
            if (existing == null) return false;
            existing.work(0);
            return true;
        }
        var vessel = GuardianCores.finishCarvedBody(player, workers.get(0).getMainHandStack());
        if (vessel == null) { failed = true; return false; }
        data.body = vessel.getUuid(); vessel.restoreEnergy(DrakeGolemBody.ENERGY_CAPACITY);
        vessel.setHealth(vessel.getMaxHealth()); return true;
    }
    private GuardianShellEntity body() {
        return data.body != null && world.getEntity(data.body) instanceof GuardianShellEntity shell && shell.isAlive() ? shell : null;
    }
    private boolean coreReady() {
        return FarmCoreBearer.ready(player, workers.get(0));
    }
    private boolean recoverCore() {
        return FarmCoreBearer.recover(player, workers.get(0), data.farm, this);
    }
    private boolean activate() {
        if (!data.activated) {
            var body = body(); if (body == null || !coreReady()) return false;
            body.work(0);
            var bearer = workers.get(0); var core = bearer.getMainHandStack();
            if (!GuardianCores.occupy(player, body, core)) { failed = true; return false; }
            bearer.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY); data.activated = true;
        }
        if (!FarmEquipment.fit(player, data.farm, FarmStorage.data(workers.get(0))::take)) return false;
        DrakeGolemBody.get(player).appearance(false, true, true);
        world.playSound(null, player.getBlockPos(), net.minecraft.sound.SoundEvents.BLOCK_BEACON_ACTIVATE,
                net.minecraft.sound.SoundCategory.NEUTRAL, 1, .8f);
        return true;
    }
    private void holdBody() {
        if (player.isSpectator() || Petrification.frozen(player) || control != null && control.active()) return;
        control = PlayerControl.tryStart(player, ESCORT, () -> new PlayerBrain() {
            public net.minecraft.world.World world() { return world; }
            public Vec3d movement() { return Vec3d.ZERO; }
            public boolean freeLook() { return true; }
            public void think() { player.setVelocity(Vec3d.ZERO); }
            public void stop() { }
        }, 0);
    }
    private void stopEscort() {
        if (control != null && control.active()) control.close(); control = null;
        if (escort != null) { escort.finish(); escort = null; }
        sscextras.events.drakes.DrakeLeashing.detachEscort(player,this);
    }
    @Override protected void releaseParticipants() {
        stopEscort(); RitualView.end(player, this);
        if (owns(GuardianPedestal.reservation(world, data.farm.at(FarmChamber.CENTER)))) {
            FarmChamber.untie(player, data.farm); FarmChamber.reset(world, data.farm);
        }
        for (var id : data.attendants) if (id != null && owns(id) && world.getEntity(id) instanceof VillagerEntity villager)
            VillagerWork.releaseWorker(villager);
    }
}
