package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.entities.cart.*;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.*;
import sscextras.entities.golem.*;
import sscextras.entities.guardian.*;
import sscextras.entities.player.*;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.entities.golem.DrakeWorkerEntity;
import sscextras.items.farm.FarmEquipment;
import sscextras.items.inventory.InventoryStorage;
import sscextras.structures.farm.FarmFields;
import sscextras.structures.farm.FarmStalls;

/** One farmer supervises a physical worker/cart trip. Save checkpoints live in FarmLaborData. */
public final class FarmRoutine extends AssignedNpcEvent {
    private final LivingEntity worker;
    private final VillagerEntity farmer;
    private final ServerWorld world;
    private final FarmLaborData data;
    private List<Vec3d> rows;
    private UUID reservedField;
    private List<Vec3d> drivingLeg = List.of();
    private CartEntity cart;
    private PlayerControl.Handle control;
    private WorkBrain brain;
    private Vec3d lastTarget;
    private double bestDistance = Double.MAX_VALUE;
    private int stalled, actionTicks, returnIndex;
    private List<Vec3d> returnRoute;
    private int seedTarget = -1;
    private List<Vec3d> clearanceRoute;
    private int clearanceIndex;
    private boolean seedsSelected;
    private String announced = "";
    private FarmRoutine(LivingEntity worker, VillagerEntity farmer, FarmLaborData data) {
        this.worker = worker; this.farmer = farmer; this.data = data; world = (ServerWorld)worker.getWorld();
        rows = FarmFields.field(world, data.binding.farm(), data.field).route(data.binding.farm());
    }
    public static FarmRoutine start(LivingEntity worker, VillagerEntity farmer, FarmLaborData data) {
        var run = new FarmRoutine(worker, farmer, data);
        if (!VillagerWork.canCarryProp(farmer)) return null;
        if (data.cart != null) {
            if (run.world.getEntity(data.cart) instanceof CartEntity found) run.cart = found;
            else if (!data.commandRequested && !data.blindingRequested) return null;
        }
        boolean needsCart = data.phase == FarmLaborData.Phase.READY || data.phase == FarmLaborData.Phase.HITCH;
        if (needsCart && !data.commandRequested && !data.blindingRequested) {
            var attached = ((CartTowing.State)worker).sscExtras$towedCart();
            if (attached != null && (attached.handLed() || attached != run.cart && !data.harvest.isEmpty())) return null;
            if (run.cart == null || attached != null && attached != run.cart) {
                var available = new LinkedHashMap<UUID, CartEntity>();
                for (var candidate : FarmStores.carts(run.world, data.binding.farm())) {
                    if (attached == null ? !candidate.hitched() : candidate == attached)
                        available.put(candidate.getUuid(), candidate);
                }
                if (available.isEmpty()) return null;
                FarmLabor.otherCartAssignments(worker).forEach(available::remove);
                var bay = FarmFields.cartPosition(run.world, data.binding.farm(), data.stall);
                run.cart = available.values().stream()
                        .min(Comparator.comparingDouble(candidate -> candidate.squaredDistanceTo(bay))).orElse(null);
                if (run.cart == null) return null;
            }
        }
        var participants = new ArrayList<UUID>(List.of(worker.getUuid(), farmer.getUuid()));
        if (run.cart != null) participants.add(run.cart.getUuid());
        if (FarmLabor.autonomous(worker) && (data.phase == FarmLaborData.Phase.HITCH || data.phase == FarmLaborData.Phase.WORK
                || data.phase == FarmLaborData.Phase.READY && !run.automaticPlayer())) {
            run.reservedField = run.reservation(FarmFields.field(run.world, data.binding.farm(), data.field));
            participants.add(run.reservedField);
        }
        if (!run.reserve(DrakeOutpostOwnership.get(run.world.getServer()).assignments(), participants)) return null;
        if (run.cart != null) { data.cart = run.cart.getUuid(); run.cart.addCommandTag(FarmStores.cartTag(data.binding.farm())); }
        farmer.wakeUp(); VillagerWork.markWorker(farmer); run.resume(); FarmLabor.dirty(worker); return run;
    }
    public void tick() {
        if (status() == Status.FINISHED) return;
        if (!worker.isAlive() || worker.isRemoved() || !farmer.isAlive() || farmer.isRemoved() || farmer.getCustomer() != null
                || farmer.getWorld() != world || worker.getWorld() != world || !owns(worker.getUuid()) || !owns(farmer.getUuid())
                || !data.binding.farm().pursuitRange(worker.getPos())
                || worker instanceof ServerPlayerEntity player && (player.isDisconnected() || !DrakeGolem.is(player)
                    || !data.binding.equals(FarmEquipment.collar(player)))) { finish(); return; }
        if (cart != null && (cart.isRemoved() || !cart.isAlive() || cart.getWorld() != world)) { finish(); return; }
        boolean automatic = FarmLabor.autonomous(worker);
        if (!automatic) {
            releaseControl();
            if (reservedField != null) { releaseParticipant(reservedField); reservedField = null; }
        } else if (reservedField == null && (data.phase == FarmLaborData.Phase.HITCH || data.phase == FarmLaborData.Phase.WORK)) {
            var plot = reservation(FarmFields.field(world, data.binding.farm(), data.field));
            if (reserve(DrakeOutpostOwnership.get(world.getServer()).assignments(), List.of(plot))) reservedField = plot;
            else { seedsSelected = false; seedTarget = -1; change(FarmLaborData.Phase.READY); }
        }
        boolean clarity = worker instanceof ServerPlayerEntity player && FarmCommands.clarity(player);
        if (data.commandRequested && !clarity) { command(); return; }
        if (data.blindingRequested && !clarity && (data.phase == FarmLaborData.Phase.REST || data.phase == FarmLaborData.Phase.READY
                || FarmFields.stable(data.binding.farm(), worker.getPos()) && (cart == null || !cart.hitched()))) {
            blind(); return;
        }
        if (!automatic && FarmLabor.resting(worker)) {
            if (cart != null && atBay() && (cart.hauler() == worker || !cart.hitched())) {
                if (cart.hauler() == worker) cart.unhitch(false);
                if (FarmStores.needsUnload(cart, data)) {
                    if (!approachCart()) return;
                    FarmLabor.collectCart(worker, farmer, cart, data);
                }
            }
            FarmStores.depositHarvest(farmer, data.binding.farm());
            FarmLabor.returned(worker, data); change(FarmLaborData.Phase.REST); finish(); return;
        }
        if (!automatic && cart != null && !cart.hitched() && !CartTowing.atHitch(cart, worker)
                && (data.phase == FarmLaborData.Phase.READY || data.phase == FarmLaborData.Phase.HITCH)) {
            var plot = FarmFields.nearPlot(world, data.binding.farm(), worker.getPos());
            if (plot != null) { watchField(plot); return; }
        }
        if ((data.phase == FarmLaborData.Phase.READY || data.phase == FarmLaborData.Phase.HITCH) && automaticPlayer()
                && !FarmLabor.workTime(world) && (data.phase == FarmLaborData.Phase.READY || cart == null
                || cart.hauler() == worker || FarmFields.stable(data.binding.farm(), cart.getPos()))) {
            change(cart != null && cart.hauler() == worker ? FarmLaborData.Phase.RETURN : FarmLaborData.Phase.PARK);
        }
        switch (data.phase) {
            case READY -> prepare();
            case HITCH -> hitch();
            case WORK -> field();
            case RETURN -> returning();
            case UNLOAD -> unload();
            case PARK -> park();
            case STORE -> {
                FarmStores.depositHarvest(farmer, data.binding.farm());
                change(FarmLaborData.Phase.REST); finish();
            }
            case REST -> finish();
        }
    }
    private void announce(String key, Object... args) {
        if (!announced.equals(key)) { announced = key; FarmLabor.hint(worker, key, args); }
    }
    private void change(FarmLaborData.Phase phase) {
        data.phase = phase; actionTicks = 0; announced = ""; stalled = 0; lastTarget = null; FarmLabor.dirty(worker);
        clearanceRoute = null;
        if (phase == FarmLaborData.Phase.RETURN) { returnRoute = null; returnIndex = 0; }
    }
    private boolean automaticPlayer() {
        return worker instanceof ServerPlayerEntity player && FarmCommands.automatic(player);
    }
    private UUID reservation(FarmFields.Field field) {
        return GuardianPedestal.reservation(world, data.binding.farm().at(new BlockPos(field.x0(), 2, field.z0())));
    }
    /** Choose only at dispatch, using the same field claims, physical stock and purchase budget as preparation. */
    private boolean selectField() {
        var farm = data.binding.farm();
        var assignments = DrakeOutpostOwnership.get(world.getServer()).assignments();
        boolean automatic = automaticPlayer();
        int count = FarmPlots.unlocked(world, farm);
        boolean completed = data.waypoint >= rows.size();
        int first = automatic && completed ? data.field + 1 : data.field;
        if (data.shiftDay < FarmLabor.day(world)) data.unproductiveFields = 0;
        for (int offset = 0; offset < (automatic ? count : 1); offset++) {
            int index = Math.floorMod(first + offset, count);
            var field = FarmFields.field(world, farm, index);
            var id = reservation(field);
            if (assignments.owner(id) != null) continue;
            if (automatic) {
                if ((data.unproductiveFields & (1 << index)) != 0
                        || !FarmStores.roomAfterSorting(cart, field.produce(), field.seed(), data.starterSeedsGiven)) continue;
                var work = field.workload(world, farm);
                if (!work.ripe() && (work.empty() == 0 || !FarmMarket.canStock((ServerPlayerEntity)worker, farmer, data, cart, field.seed()))) continue;
                seedTarget = Math.max(FarmStores.SEED_RESERVE, work.empty());
            }
            if (!reserve(assignments, List.of(id))) continue;
            reservedField = id;
            if (index != data.field || completed) { data.waypoint = 0; data.workedThisPass = false; }
            data.field = index; rows = field.route(farm); FarmLabor.dirty(worker);
            return true;
        }
        return false;
    }
    private boolean approach(Vec3d at, double reach) {
        return approach(at, reach, null);
    }
    private boolean approachCart() {
        return approach(cart.getPos(), 2, cart.getBoundingBox());
    }
    private boolean approach(Vec3d at, double reach, Box surface) {
        farmer.getLookControl().lookAt(at);
        double distance = surface == null ? farmer.squaredDistanceTo(at) : surface.squaredMagnitude(farmer.getPos());
        if (distance <= reach * reach) { farmer.getNavigation().stop(); return true; }
        java.util.function.Predicate<Box> inReach = box -> {
            var feet = new Vec3d(box.getCenter().x, box.minY, box.getCenter().z);
            return (surface == null ? feet.squaredDistanceTo(at) : surface.squaredMagnitude(feet)) <= reach * reach;
        };
        var station = VillagerWork.safeStation(farmer, at.add(2, 0, 0), inReach);
        return station != null && VillagerWork.walk(farmer, station, .8, VillagerWork.Recovery.DISTANT, inReach);
    }
    private void prepare() {
        if (cart == null) { finish(); return; }
        if (!FarmLabor.autonomous(worker) && cart.hauler() == worker && !cart.handLed()
                && !FarmFields.stable(data.binding.farm(), cart.getPos())) { startField(); return; }
        if (FarmLabor.autonomous(worker) && reservedField == null && !selectField()) {
            if (!automaticPlayer()) { finish(); return; }
            // Crops can ripen or another worker can release land while this player rests.
            data.shiftDay = FarmLabor.day(world); data.nextAttempt = world.getTime() + 600;
            data.unproductiveFields = 0; // Recheck the live plots after the rest interval.
            if (FarmLabor.resting(worker)) { change(FarmLaborData.Phase.REST); finish(); }
            else change(FarmLaborData.Phase.PARK);
            return;
        }
        if (!openStall()) { hold(); return; }
        if (FarmLabor.resting(worker) && FarmLabor.autonomous(worker)) wake();
        var seed = FarmFields.field(world, data.binding.farm(), data.field).seed();
        if (seedTarget < 0) seedTarget = FarmMarket.seedTarget(world, data.binding.farm(), data.field);
        if (!seedsSelected) {
            if (!approachCart()) return;
            boolean keepStarterWheat = false;
            if (worker instanceof ServerPlayerEntity player) {
                if (!data.starterSeedsGiven) FarmMarket.starterSeeds(player, farmer);
                keepStarterWheat = data.starterSeedsGiven;
            }
            if (FarmLabor.autonomous(worker)) FarmStores.selectSeed(farmer, cart, seed, keepStarterWheat);
            FarmStores.depositHarvest(farmer, data.binding.farm()); seedsSelected = true;
        }
        boolean atStable = FarmFields.stable(data.binding.farm(), cart.getPos());
        if (!atStable && FarmStorage.data(farmer).seeds.isEmpty()) {
            var supply = FarmStores.seedSource(farmer, data.binding.farm(), cart, seed, seedTarget);
            if (supply != null) {
                VillagerWork.prop(farmer, seed);
                if (VillagerWork.walk(farmer, supply.stand(), .8, true)) FarmStores.takeSeeds(farmer, supply, cart, seed, seedTarget);
                return;
            }
        }
        if (!approachCart()) return;
        if (atStable) FarmStores.stockAtCart(farmer, data.binding.farm(), cart, seed, seedTarget);
        FarmStores.refill(farmer, cart);
        FarmMarket.prepare(worker, farmer, data, cart, seedTarget);
        data.departed = false;
        data.shiftDay = FarmLabor.day(world);
        hitch();
    }
    private void hitch() {
        if (cart == null) { finish(); return; }
        if (worker instanceof ServerPlayerEntity player && !data.starterSeedsGiven) FarmMarket.starterSeeds(player, farmer);
        if (cart.hauler() == worker && !cart.handLed()) { startField(); return; }
        if (cart.hitched() || ((CartTowing.State)worker).sscExtras$towedCart() != null) { finish(); return; }
        if (data.phase != FarmLaborData.Phase.HITCH) change(FarmLaborData.Phase.HITCH);
        if (!FarmLabor.autonomous(worker) && worker.squaredDistanceTo(cart) > 100 && !FarmFields.stable(data.binding.farm(), cart.getPos())) {
            VillagerWork.clearProp(farmer); approach(worker.getPos(),4); return;
        }
        if (!openStall()) { hold(); return; }
        var target = cart.local(0, 0, CartTowing.towLength(worker));
        boolean ready = CartTowing.atHitch(cart, worker);
        if (ready) hold();
        else {
            reportToCart();
            if (!FarmLabor.autonomous(worker) || !walkingAroundCart(target)) moveWorker(target, false);
        }
        VillagerWork.prop(farmer, Items.LEAD);
        if (!approach(target, 3) || !ready) { actionTicks = 0; return; }
        if (++actionTicks % 10 == 0) farmer.swingHand(Hand.MAIN_HAND);
        if (actionTicks >= 30 && cart.hitch(worker, worker instanceof ServerPlayerEntity player ? player : null, false)) {
            sound(SoundEvents.ENTITY_LEASH_KNOT_PLACE); startField();
        }
    }
    private void reportToCart() {
        if (!(worker instanceof ServerPlayerEntity player) || cart.getUuid().equals(data.reportedCart)
                || worker.squaredDistanceTo(cart) <= 36) return;
        if (FarmCommands.automatic(player)) return;
        if (!world.getEntitiesByClass(CartEntity.class, worker.getBoundingBox().expand(6),
                other -> other.isAlive() && worker.squaredDistanceTo(other) <= 36).isEmpty()) return;
        data.reportedCart = cart.getUuid();
        FarmLabor.dirty(worker);
        FarmLabor.hint(player, "report_to_cart");
    }
    private void startField() {
        data.reportedCart = null;
        drivingLeg = List.of();
        if (!data.departed) {
            data.drivingStep = 0;
            data.rejoinRow = data.waypoint >= 2;
        }
        change(FarmLaborData.Phase.WORK);
    }
    private void field() {
        if (cart == null) { finish(); return; }
        boolean automatic = FarmLabor.autonomous(worker);
        if (!automatic && data.departed && atBay() && (cart.hauler() == worker || !cart.hitched())) {
            change(FarmLaborData.Phase.UNLOAD); return;
        }
        if (cart.hauler() != worker || cart.handLed()) { change(FarmLaborData.Phase.HITCH); return; }
        boolean stable = FarmFields.stable(data.binding.farm(), cart.getPos());
        if (!stable && !data.departed) { data.departed = true; FarmLabor.dirty(worker); }
        if (automatic && worker instanceof ServerPlayerEntity) {
            if (!data.workedThisPass && cart.working()) { data.workedThisPass = true; FarmLabor.dirty(worker); }
            if (data.waypoint >= rows.size() && !data.workedThisPass) data.unproductiveFields |= 1 << data.field;
        }
        var field = FarmFields.field(world, data.binding.farm(), data.field);
        if (automatic && (!FarmLabor.workTime(world) || FarmLabor.needsCharge(worker) || data.waypoint >= rows.size()
                || !InventoryStorage.space(cart, field.produce().getDefaultStack()))) {
            change(FarmLaborData.Phase.RETURN); return;
        }
        if (!automatic && FarmLabor.needsCharge(worker)) announce("return_to_pedestal", data.stall + 1);
        else announce("plot_assignment");
        if (!automatic) {
            var current = FarmFields.nearPlot(world, data.binding.farm(), worker.getPos());
            if (current != null) watchField(current);
            else if (data.departed) { VillagerWork.clearProp(farmer); approach(worker.getPos(), 4); }
            else { VillagerWork.clearProp(farmer); farmer.getLookControl().lookAt(worker); }
            return;
        }
        while (data.waypoint < rows.size()) {
            if (drivingLeg.isEmpty()) {
                drivingLeg = field.towingLeg(data.binding.farm(), rows, data.waypoint, CartTowing.towLength(worker), data.rejoinRow);
                data.drivingStep = Math.min(data.drivingStep, drivingLeg.size() - 1);
            }
            if (!moveWorker(drivingLeg.get(data.drivingStep), true, data.waypoint < 2 ? .8 : .4)) break;
            if (++data.drivingStep >= drivingLeg.size()) {
                data.waypoint++; data.drivingStep = 0; data.rejoinRow = false; drivingLeg = List.of();
            }
            FarmLabor.dirty(worker);
        }
        watchField(field);
    }
    private void watchField(FarmFields.Field field) {
        VillagerWork.clearProp(farmer); farmer.getLookControl().lookAt(worker);
        if (!data.departed && FarmLabor.autonomous(worker)) { farmer.getNavigation().stop(); return; }
        var local = worker.getPos().subtract(Vec3d.of(data.binding.farm().origin()));
        var watch = FarmFields.point(data.binding.farm(), field.x0() - 3.5, MathHelper.clamp(local.z, field.z0() - 5, field.z1() + 6));
        VillagerWork.walk(farmer, watch, .65, VillagerWork.Recovery.NONE);
    }
    private boolean atBay() { return FarmFields.atBay(world, data.binding.farm(), data.stall, cart.getPos()); }
    private void returning() {
        if (cart == null) { change(FarmLaborData.Phase.PARK); return; }
        if (cart.hauler() != worker || cart.handLed()) { change(FarmLaborData.Phase.HITCH); return; }
        if (!FarmLabor.autonomous(worker)) {
            change(atBay() ? FarmLaborData.Phase.UNLOAD : FarmLaborData.Phase.WORK); return;
        }
        if (returnRoute == null) {
            var farm = data.binding.farm(); var local = worker.getPos().subtract(Vec3d.of(farm.origin()));
            var field = FarmFields.field(world, data.binding.farm(), data.field);
            double headland = Math.abs(local.z - field.northHeadland()) < Math.abs(local.z - field.southHeadland()) ? field.northHeadland() : field.southHeadland();
            if (FarmPlots.layoutVersion(world, farm) >= 4) {
                var destination = FarmFields.hitchPoint(world, farm, data.stall);
                var route = new ArrayList<Vec3d>();
                if (!FarmFields.stable(farm, worker.getPos())) {
                    route.add(FarmFields.point(farm, local.x, headland));
                    route.add(FarmFields.point(farm, field.accessLane(), headland));
                    route.add(FarmFields.point(farm, field.accessLane(), 47.5));
                } else route.add(FarmFields.point(farm, local.x, 41.5));
                route.add(FarmFields.point(farm, destination.x - farm.origin().getX(), 41.5));
                route.add(destination); returnRoute = List.copyOf(route);
            } else if (FarmFields.stable(farm, worker.getPos())) returnRoute = List.of(FarmFields.hitchPoint(world, farm, data.stall));
            else returnRoute = List.of(FarmFields.point(farm, local.x, headland), FarmFields.point(farm, field.accessLane(), headland),
                    FarmFields.point(farm, field.accessLane(), 47.5), FarmFields.hitchPoint(world, farm, data.stall));
        }
        var destination = FarmFields.hitchPoint(world, data.binding.farm(), data.stall);
        announce("return_with_harvest");
        if (moveWorker(returnRoute.get(returnIndex), returnIndex == 0) && ++returnIndex >= returnRoute.size()) change(FarmLaborData.Phase.UNLOAD);
        VillagerWork.walk(farmer, destination.add(2.5, 0, 0), .8, true);
    }
    private void unload() {
        if (cart == null || !FarmFields.stable(data.binding.farm(), cart.getPos()) || !FarmLabor.autonomous(worker) && !atBay()) {
            if (cart != null) cart.workOpen(false);
            change(FarmLaborData.Phase.RETURN); return;
        }
        hold(); VillagerWork.prop(farmer, FarmFields.field(world, data.binding.farm(), data.field).produce());
        if (!approachCart()) return;
        cart.workOpen(true);
        if (++actionTicks % 10 == 0) farmer.swingHand(Hand.MAIN_HAND);
        if (actionTicks < 40) return;
        FarmLabor.collectCart(worker, farmer, cart, data);
        cart.workOpen(false); sound(SoundEvents.BLOCK_CHEST_CLOSE);
        if (!FarmLabor.autonomous(worker)) {
            FarmLabor.returned(worker, data);
            data.departed = false;
            if (cart.hauler() == worker && !data.blindingRequested) { startField(); return; }
            change(FarmLaborData.Phase.READY); finish(); return;
        }
        if (automaticPlayer() && FarmLabor.workTime(world) && !FarmLabor.needsCharge(worker)) {
            FarmLabor.returned(worker, data);
            if (reservedField != null) { releaseParticipant(reservedField); reservedField = null; }
            seedsSelected = false; seedTarget = -1;
            if (!data.blindingRequested) { change(FarmLaborData.Phase.READY); return; }
        }
        if (cart.hauler() == worker) cart.unhitch(false);
        change(FarmLaborData.Phase.PARK);
    }
    private void park() {
        if (!FarmLabor.autonomous(worker)) { change(FarmLaborData.Phase.READY); finish(); return; }
        // Set down the implement before stepping onto the pedestal.
        if (cart != null && cart.hauler() == worker) cart.unhitch(false);
        var home = FarmStalls.home(world,data.binding.farm(),data.stall);
        if (!world.isChunkLoaded(home) || !DrakePedestal.intact(world, home)) { finish(); return; }
        var slab = world.getBlockState(home);
        var target = DrakePedestal.position(home, slab);
        if (FarmLabor.needsCharge(worker)) announce("return_to_pedestal", data.stall + 1);
        if (FarmLabor.resting(worker)) { FarmLabor.returned(worker, data); change(FarmLaborData.Phase.STORE); return; }
        if (walkingAroundCart(target)) { approach(worker.getPos(),3); return; }
        if (!openStall()) { hold(); return; }
        boolean arrived = moveWorker(target, false);
        var room = DrakePedestal.clearance(home, slab);
        if (farmer.getBoundingBox().intersects(room)) {
            var front = slab.get(DrakePedestal.FACING);
            var stand = VillagerWork.safeStation(farmer, target.add(front.getOffsetX() * 3, 0, front.getOffsetZ() * 3),
                    box -> !room.intersects(box));
            if (stand != null) VillagerWork.walk(farmer, stand, .8, true);
            return;
        }
        if (!approach(worker.getPos(), 3) || !arrived) return;
        releaseControl();
        boolean rested = worker instanceof DrakeWorkerEntity nativeWorker ? nativeWorker.restOnPedestal()
                : DrakeGolemBody.get((ServerPlayerEntity)worker).restOnPedestal(home);
        if (rested) { FarmLabor.returned(worker, data); change(FarmLaborData.Phase.STORE); }
    }
    private boolean walkingAroundCart(Vec3d target) {
        if (clearanceRoute == null || clearanceRoute.get(clearanceRoute.size()-1).squaredDistanceTo(target) > .25) {
            clearanceRoute = aroundCart(target); clearanceIndex = 0;
        }
        if (clearanceIndex >= clearanceRoute.size()-1) return false;
        if (moveWorker(clearanceRoute.get(clearanceIndex), true)) clearanceIndex++;
        return true;
    }
    private List<Vec3d> aroundCart(Vec3d target) {
        if (cart == null) return List.of(target);
        // Native navigation ignores entities. Use the actual axis-aligned collision box, including the worker's width.
        var obstacle = cart.getBoundingBox().expand(worker.getWidth() * .5 - .01, 0, worker.getWidth() * .5 - .01);
        var from = worker.getPos();
        // Leave more clearance than the waypoint arrival tolerance so the next leg cannot cut a corner.
        var bounds = obstacle.expand(1.2, 0, 1.2);
        if (!bounds.contains(from.add(0,.5,0)) && clearCartLine(obstacle, from, target)) return List.of(target);
        var exitRoute = new ArrayList<Vec3d>();
        // A linked hauler ignores its cart's collision. Step out first if unhitching leaves their bounds overlapping.
        if (obstacle.contains(from.add(0,.5,0))) {
            var exits = List.of(new Vec3d(bounds.minX, from.y, from.z), new Vec3d(bounds.maxX, from.y, from.z),
                    new Vec3d(from.x, from.y, bounds.minZ), new Vec3d(from.x, from.y, bounds.maxZ));
            from = exits.stream().min(Comparator.comparingDouble(worker::squaredDistanceTo)).orElseThrow();
            exitRoute.add(from);
        }
        var corners = List.of(new Vec3d(bounds.minX, from.y, bounds.minZ), new Vec3d(bounds.maxX, from.y, bounds.minZ),
                new Vec3d(bounds.maxX, from.y, bounds.maxZ), new Vec3d(bounds.minX, from.y, bounds.maxZ));
        List<Vec3d> result = List.of(target); double shortest = Double.MAX_VALUE;
        for (var first : corners) for (var second : corners) {
            if (!clearCartLine(obstacle, from, first) || !clearCartLine(obstacle, first, second) || !clearCartLine(obstacle, second, target)) continue;
            double length = from.distanceTo(first) + first.distanceTo(second) + second.distanceTo(target);
            if (length < shortest) { shortest = length; result = first.equals(second) ? List.of(first, target) : List.of(first, second, target); }
        }
        exitRoute.addAll(result); return List.copyOf(exitRoute);
    }
    private static boolean clearCartLine(Box obstacle, Vec3d from, Vec3d to) {
        var start = from.add(0,.5,0); var end = to.add(0,.5,0);
        return !obstacle.contains(start) && !obstacle.contains(end) && obstacle.raycast(start, end).isEmpty();
    }
    private boolean openStall() {
        var home = FarmStalls.home(world,data.binding.farm(),data.stall);
        var state = world.getBlockState(home); if (!DrakePedestal.isPedestal(state)) return true;
        var front = state.get(DrakePedestal.FACING);
        for (var gate : FarmStalls.exitGates(world, home)) {
            var block = world.getBlockState(gate);
            if (!(block.getBlock() instanceof net.minecraft.block.FenceGateBlock) || block.get(net.minecraft.block.FenceGateBlock.OPEN)) continue;
            if (!VillagerWork.walk(farmer, Vec3d.ofBottomCenter(gate.offset(front)), .8, true)
                    || !VillagerWork.openGate(farmer, gate)) return false;
        }
        return true;
    }
    private void command() {
        if (worker instanceof ServerPlayerEntity player) {
            if (FarmEquipment.command(player) || FarmCommands.request(player)) {
                data.commandRequested = false; FarmLabor.dirty(worker);
            }
            finish(); return;
        }
        VillagerWork.prop(farmer, FarmEquipment.stack(true, data.binding));
        announce("command_fitting");
        if (!approach(worker.getPos(), 2.5) || !farmer.canSee(worker)) { actionTicks = 0; return; }
        if (++actionTicks % 10 == 0) farmer.swingHand(Hand.MAIN_HAND);
        if (actionTicks < 40) return;
        if (worker instanceof DrakeWorkerEntity nativeWorker) { data.nativeCommand = true; nativeWorker.commandCollar(true); }
        data.commandRequested = false; actionTicks = 0; announced = "";
        FarmLabor.dirty(worker); sound(SoundEvents.ITEM_ARMOR_EQUIP_CHAIN); FarmLabor.hint(worker, "command_fitted");
    }
    private void blind() {
        if (FarmLabor.eyeless(worker)) { data.blindingRequested = false; FarmLabor.dirty(worker); return; }
        if (worker instanceof ServerPlayerEntity player) {
            releaseControl(); wake();
            if (FarmConversions.requestBlinding(player, data.binding.farm())) {
                FarmLabor.dirty(worker); finish();
            }
            return;
        }
        if (!approach(worker.getPos(), 2.5) || !farmer.canSee(worker)) { actionTicks = 0; return; }
        ((DrakeWorkerEntity)worker).stopWorkRoute();
        String phase = actionTicks < 40 ? "prepare_eyes" : actionTicks < 120 ? "seal_eyes" : "smooth_eyes";
        FarmBlindingRitual.perform(farmer, worker, phase, actionTicks++);
        if (actionTicks >= 220) {
            data.nativeEyeless = true; data.blindingRequested = false; ((DrakeWorkerEntity)worker).eyeless(true);
            actionTicks = 0; FarmLabor.dirty(worker);
        }
    }
    private void wake() {
        if (worker instanceof DrakeWorkerEntity nativeWorker) nativeWorker.wakeFromPedestal();
        else if (FarmLabor.resting(worker)) { releaseControl(); DrakeGolemBody.get((ServerPlayerEntity)worker).toggleStatue(); }
    }
    private boolean moveWorker(Vec3d destination, boolean straight) {
        return moveWorker(destination, straight, .8);
    }
    private boolean moveWorker(Vec3d destination, boolean straight, double horizontalTolerance) {
        var delta = destination.subtract(worker.getPos());
        double distance = delta.length();
        // Keep the normal height allowance when steering across raised headland lanterns.
        if (distance < .8 && delta.horizontalLengthSquared() < horizontalTolerance * horizontalTolerance) { hold(); return true; }
        if (!FarmLabor.autonomous(worker)) return false;
        if (FarmLabor.resting(worker)) wake();
        if (FarmLabor.energy(worker) <= 0) { finish(); return false; }
        if (worker instanceof ServerPlayerEntity player && FarmCommands.clarity(player)) { releaseControl(); return false; }
        if (lastTarget == null || lastTarget.squaredDistanceTo(destination) > .1) { lastTarget = destination; bestDistance = distance; stalled = 0; }
        if (distance < bestDistance - .2) { bestDistance = distance; stalled = 0; }
        else if (++stalled > 240) { FarmLabor.hint(worker, "route_blocked"); data.nextAttempt = world.getTime() + 200; finish(); return false; }
        // Native navigation may finish a block short of a hitch or slab center; walk the last clear approach normally.
        boolean direct = distance <= 3 || straight && distance <= 10;
        if (worker instanceof DrakeWorkerEntity nativeWorker) nativeWorker.walkTo(destination, direct);
        else {
            if (!takeControl()) return false;
            brain.destination(destination, direct);
        }
        return false;
    }
    private boolean takeControl() {
        if (!(worker instanceof ServerPlayerEntity player) || !FarmCommands.automatic(player) || FarmCommands.ritualActive(player)) return false;
        if (control == null || !control.active()) {
            brain = new WorkBrain(player);
            control = PlayerControl.tryStart(player, FarmLabor.CONTROL, () -> brain, 0);
        }
        return control != null && control.active();
    }
    private void hold() {
        if (worker instanceof DrakeWorkerEntity nativeWorker) nativeWorker.stopWorkRoute();
        else if (FarmLabor.autonomous(worker) && !FarmLabor.resting(worker) && takeControl()) brain.destination(null, false);
    }
    private void releaseControl() { if (control != null && control.active()) control.close(); control = null; brain = null; }
    private void sound(SoundEvent sound) { world.playSound(null, farmer.getBlockPos(), sound, SoundCategory.NEUTRAL, .7f, 1); }
    @Override protected void releaseParticipants() {
        releaseControl();
        if (cart != null) { cart.workOpen(false); if (cart.hauler() == farmer) cart.unhitch(false); }
        if (worker instanceof DrakeWorkerEntity nativeWorker) nativeWorker.stopWorkRoute();
        if (owns(farmer.getUuid())) VillagerWork.releaseWorker(farmer);
    }
    private final class WorkBrain implements PlayerBrain {
        private final ServerPlayerEntity player;
        private GuardianEscort escort;
        private Vec3d destination, movement = Vec3d.ZERO;
        private boolean straight;
        WorkBrain(ServerPlayerEntity player) { this.player = player; }
        public net.minecraft.world.World world() { return world; }
        public boolean freeLook() { return true; }
        public boolean independentLook() { return true; }
        void destination(Vec3d at, boolean direct) {
            if (!Objects.equals(destination, at) || straight != direct) { if (escort != null) escort.stop(); escort = null; }
            destination = at; straight = direct;
        }
        public void think() {
            movement = Vec3d.ZERO;
            if (!FarmCommands.automatic(player)) { player.setJumping(false); releaseControl(); return; }
            if (destination == null) { player.setJumping(false); return; }
            if (straight) {
                var delta = destination.subtract(player.getPos());
                if (delta.horizontalLengthSquared() < .1) return;
                movement = GuardianEscort.forward(player, delta);
                player.setJumping(false);
            } else {
                if (escort == null) {
                    escort = new GuardianEscort(player, destination);
                    escort.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.GENERIC_FOLLOW_RANGE).setBaseValue(256);
                }
                escort.guideForward(); movement = escort.input();
            }
        }
        public Vec3d movement() { return movement; }
        public void stop() { if (escort != null) escort.stop(); escort = null; movement = Vec3d.ZERO; }
    }
}
