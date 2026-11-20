package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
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
            RitualStage.afterAndWhen("carve", 240, r -> r.body() != null, r -> { r.body().work(0); return true; }),
            RitualStage.afterAndWhen("activate", 60, r -> r.data.activated || r.coreReady(), FarmGolemRitual::activate),
            RitualStage.afterAndWhen("release", 40, r -> true, r -> {
                if (!FarmStalls.assign(r.player, r.data.farm)) FarmConversions.hint(r.player, "awaiting_stall");
                FarmConversions.hint(r.player, "activated"); return true;
            }));
    private final ServerPlayerEntity player;
    private final ServerWorld world;
    private final FarmConversionState.Admission data;
    private final List<VillagerEntity> workers = new ArrayList<>();
    private PlayerControl.Handle control;
    private final FarmMeal meal = new FarmMeal();
    private sscextras.events.LeashEscortEvent escort;
    private String announced = "";
    private boolean failed, leftPen;
    private int entranceStep, preparationTicks;
    private BlockPos departurePedestal;

    public FarmGolemRitual(ServerPlayerEntity player, FarmConversionState.Admission data) {
        super(STAGES, data.ritual); this.player = player; this.data = data; world = player.getServerWorld();
    }
    public void tick() {
        if (status() == Status.FINISHED) return;
        String phase = stages.current().id();
        boolean assigned = assignWorkers();
        boolean ready = assigned && FarmChamber.intact(world, data.farm);
        if (ready) {
            resume();
            if (!phase.equals(announced)) {
                announced = phase;
                if (!phase.equals("escort") || !atChamber()) FarmConversions.hint(player, phase);
            }
            if (phase.equals("escort")) {
                boolean gathered = leverStations();
                ready = guide() && gathered && station(workers.get(0), FarmChamber.GUIDE);
            }
            else {
                RitualView.begin(player, this);
                holdBody();
                if ((phase.equals("drain") || phase.equals("extract")) && !Petrification.stone(player)) {
                    data.ritual = new RitualProgress(); FarmConversionState.get(player.getServer()).markDirty();
                    finish(); return;
                }
                if ((phase.equals("carve") || phase.equals("activate") && !data.activated) && body() == null) ready = false;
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
        if (!owns(chamber) && stages.current().id().equals("escort") && !FarmChamber.available(player, data.farm, this)) return false;
        if (!reserve(table, List.of(player.getUuid(), chamber))) return false;
        if (workers.size() == 3 && workers.stream().allMatch(v -> v.isAlive() && !v.isRemoved()
                && v.getCustomer() == null && owns(v.getUuid()))) return true;
        var candidates = FarmConversions.residents(world, data.farm);
        candidates.sort(Comparator.comparingDouble(v -> v.getUuid().equals(data.caretaker) ? -1 : v.squaredDistanceTo(player)));
        while (data.attendants.size() < 3) data.attendants.add(null);
        workers.clear();
        for (int i = 0; i < 3; i++) {
            var previous = data.attendants.get(i);
            var actor = previous != null && world.getEntity(previous) instanceof VillagerEntity villager
                    && villager.isAlive() && villager.getCustomer() == null ? villager : null;
            if (actor != null && !reserve(table, List.of(actor.getUuid()))) actor = null;
            if (actor == null) {
                if (previous != null && owns(previous) && world.getEntity(previous) instanceof VillagerEntity old) {
                    VillagerWork.releaseWorker(old); releaseParticipant(previous);
                }
                for (var candidate : candidates) {
                    if (data.attendants.contains(candidate.getUuid()) || !handAvailable(candidate, player)) continue;
                    if (previous == null ? reserve(table, List.of(candidate.getUuid())) : replaceParticipant(previous, candidate.getUuid())) {
                        actor = candidate; data.attendants.set(i, actor.getUuid()); break;
                    }
                }
            }
            if (actor == null) return false;
            actor.addCommandTag("ssc_extras_guardian_worker"); actor.wakeUp(); workers.add(actor);
        }
        return true;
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
            if (!data.confiscated) {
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
                if (++preparationTicks < 40) return false;
                FarmStorage.confiscate(player, guide); data.confiscated=true;
                FarmConversions.hint(player, "confiscated");
            }
            if (!FarmTrainingEvent.removeTrainingSet(player, guide)) return false;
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
            if (!sscextras.events.drakes.DrakeLeashing.attachEscort(player,guide,this)) return false;
            escort=sscextras.events.LeashEscortEvent.start(guide,player,FarmChamber.center(data.farm),this);
            if (escort==null) { sscextras.events.drakes.DrakeLeashing.detachEscort(player,this);return false; }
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
            for(var gate:data.farm.waitingGates()) if (!VillagerWork.closeGate(guide,gate)) {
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

    private boolean arrive() {
        FarmChamber.gates(world, data.farm, false);
        player.setVelocity(Vec3d.ZERO); player.setSprinting(false);
        RitualView.begin(player, this);
        return true;
    }
    private boolean station(VillagerEntity villager, BlockPos local) {
        var safe = VillagerWork.safeStation(villager, Vec3d.ofBottomCenter(data.farm.at(local)));
        if (safe == null) return false;
        boolean ready = VillagerWork.walk(villager, safe, .8, true);
        villager.getLookControl().lookAt(FarmChamber.center(data.farm).x, FarmChamber.center(data.farm).y + 1,
                FarmChamber.center(data.farm).z);
        return ready;
    }
    private boolean leverStations() {
        boolean left = station(workers.get(1), FarmChamber.STATIONS[0]);
        boolean right = station(workers.get(2), FarmChamber.STATIONS[1]);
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
                world.playSound(null, body().getBlockPos(), net.minecraft.sound.SoundEvents.ENTITY_VILLAGER_WORK_MASON,
                        net.minecraft.sound.SoundCategory.NEUTRAL, .7f, .85f);
                world.spawnParticles(ParticleTypes.ENCHANT, center.x, center.y + 1, center.z, 8, .7,.6,.7,.1);
            }
        }
        return true;
    }
    private boolean extract() {
        if (data.body != null) return body() != null;
        float facing = Petrification.state(player).bodyYaw;
        FarmChamber.untie(player, data.farm);
        // Carving begins with the approved stone rig. The real player form changes before its vessel is captured.
        TransformManager.immediatelyTransform(player, DrakeGolem.FORM);
        DrakeGolemBody.get(player).appearance(false, false, false);
        var bearer = workers.get(0);
        var vessel = GuardianCores.sealForRitual(player, facing, core -> {
            VillagerWork.clearProp(bearer); bearer.equipStack(EquipmentSlot.MAINHAND, core);
            bearer.setEquipmentDropChance(EquipmentSlot.MAINHAND, 2); GuardianCores.observe(core, bearer, "entity");
        });
        if (vessel == null) { failed = true; return false; }
        data.body = vessel.getUuid(); vessel.work(100); vessel.energy = DrakeGolemBody.ENERGY_CAPACITY;
        vessel.setHealth(vessel.getMaxHealth()); return true;
    }
    private GuardianShellEntity body() {
        return data.body != null && world.getEntity(data.body) instanceof GuardianShellEntity shell && shell.isAlive() ? shell : null;
    }
    private boolean coreReady() {
        var id = RuneboundGuardian.state(player).coreId;
        return id != null && Objects.equals(id, GuardianCores.id(workers.get(0).getMainHandStack()));
    }
    private boolean recoverCore() {
        if (coreReady()) return true;
        var record = GuardianCores.record(player); if (record == null || record.destroyed || record.holder == null) return false;
        var holder = world.getEntity(record.holder);
        if (holder instanceof VillagerEntity bearer && bearer.isAlive()
                && data.farm.equals(FarmStorage.data(bearer).farm)
                && (owns(bearer.getUuid()) || DrakeOutpostOwnership.get(player.getServer()).assignments().owner(bearer.getUuid()) == null)
                && Objects.equals(record.id, GuardianCores.id(bearer.getMainHandStack()))) {
            var guide = workers.get(0);
            if (guide.squaredDistanceTo(bearer) > 4) { VillagerWork.walk(guide, bearer.getPos(), .8, true); return false; }
            VillagerWork.clearProp(guide);
            if (!guide.getMainHandStack().isEmpty()) return false;
            var core = bearer.getMainHandStack(); bearer.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            guide.equipStack(EquipmentSlot.MAINHAND, core); guide.setEquipmentDropChance(EquipmentSlot.MAINHAND, 2);
            GuardianCores.observe(core, guide, "entity"); return true;
        }
        if (!(holder instanceof ItemEntity item) || !Objects.equals(record.id, GuardianCores.id(item.getStack()))) return false;
        var guide = workers.get(0);
        if (guide.squaredDistanceTo(item) > 4) { VillagerWork.walk(guide, item.getPos(), .8, true); return false; }
        VillagerWork.clearProp(guide); if (!guide.getMainHandStack().isEmpty()) return false;
        var core = item.getStack(); item.setStack(ItemStack.EMPTY); item.discard();
        guide.equipStack(EquipmentSlot.MAINHAND, core); guide.setEquipmentDropChance(EquipmentSlot.MAINHAND, 2);
        GuardianCores.observe(core, guide, "entity"); return true;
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
