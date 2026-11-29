package sscextras.events.farm;

import static net.minecraft.SharedConstants.TICKS_PER_IN_GAME_DAY;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.*;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import sscextras.config.FarmWorkConfig;
import sscextras.entities.cart.*;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.entities.golem.*;
import sscextras.entities.guardian.*;
import sscextras.entities.player.PlayerControl;
import sscextras.entities.golem.DrakeWorkerEntity;
import sscextras.structures.farm.FarmSite;
import sscextras.items.farm.FarmEquipment;
import sscextras.structures.farm.FarmFields;
import sscextras.structures.farm.FarmStalls;

/** Farm policy over native actors/inventories and the shared event, cart, energy and ritual owners. */
public final class FarmLabor {
    public static final Identifier CONTROL = FarmCommands.CONTROL;
    private FarmLabor() { }
    public static long day(ServerWorld world) { return Math.floorDiv(world.getTimeOfDay(), TICKS_PER_IN_GAME_DAY); }
    public static boolean workTime(net.minecraft.world.World world) {
        long clock = Math.floorMod(world.getTimeOfDay(), TICKS_PER_IN_GAME_DAY); return clock >= 1000 && clock < 11000;
    }
    public static FarmLaborData account(LivingEntity worker) {
        return worker.getWorld() instanceof ServerWorld world ? FarmConversionState.get(world.getServer()).labor.get(worker.getUuid()) : null;
    }
    static java.util.stream.Stream<UUID> otherCartAssignments(LivingEntity worker) {
        return FarmConversionState.get(worker.getServer()).labor.entrySet().stream()
                .filter(entry -> !worker.getUuid().equals(entry.getKey()))
                .map(entry -> entry.getValue().cart).filter(Objects::nonNull);
    }
    /** A returning worker's saved bay identifies their account even if a restraint was lost. */
    static void meetFarmer(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!DrakeGolem.is(player) || player.isCreative() || player.isSpectator() || RuneboundGuardian.state(player).detached
                || FarmConversionState.get(player.getServer()).admissions.containsKey(player.getUuid())) return;
        var existing = account(player);
        if (existing != null && existing.freedomPaid) return;
        var claim = FarmStalls.claim(player);
        var binding = new FarmEquipment.Binding(player.getWorld().getRegistryKey(), FarmStorage.data(farmer).farm);
        if (claim == null || !claim.world().equals(binding.world()) || !claim.farm().equals(binding.farm())) return;
        if (!FarmEquipment.fitted(player, binding))
            FarmEquipment.fit(player, binding.farm(), FarmStorage.data(farmer)::take);
        enroll(player, binding, claim.stall());
    }
    private static FarmLaborData enroll(LivingEntity worker, FarmEquipment.Binding binding, int stall) {
        var state = FarmConversionState.get(worker.getServer()); var data = state.labor.get(worker.getUuid());
        if (data == null || !data.binding.equals(binding)) {
            if (data != null && data.run != null) data.run.finish();
            var old = data;
            data = new FarmLaborData(); data.binding = binding; data.stall = stall;
            if (old != null && worker instanceof ServerPlayerEntity) {
                data.remainder = old.remainder;
                data.goodDays = old.goodDays; data.goodDay = old.goodDay;
                data.feeDay = old.feeDay; data.paidDay = old.paidDay;
                data.commandRequested = old.commandRequested; data.blindingRequested = old.blindingRequested;
                data.starterSeedsGiven = old.starterSeedsGiven;
                data.unclaimedWages = old.unclaimedWages;
            }
            data.field = Math.floorMod(stall, FarmPlots.unlocked((ServerWorld)worker.getWorld(), binding.farm()));
            state.labor.put(worker.getUuid(), data); state.markDirty();
            hint(worker, "purpose", FarmWorkConfig.electricity());
        }
        return data;
    }
    public static void tick(ServerPlayerEntity player) {
        tickPlayer(player);
        var guides = (FarmPresentation)player;
        boolean sealed = DrakeGolemBody.sealedSight(player);
        var data = account(player);
        guides.sscExtras$workCart(sealed && data != null && !data.freedomPaid && data.binding.world().equals(player.getWorld().getRegistryKey())
                ? data.cart : workCart(player));
        guides.sscExtras$sightPedestal(sealed ? sightPedestal(player) : null);
    }
    private static GlobalPos sightPedestal(ServerPlayerEntity player) {
        var claim = FarmStalls.claim(player);
        var world = player.getServerWorld();
        if (claim != null) return claim.world().equals(world.getRegistryKey())
                ? GlobalPos.create(claim.world(), FarmStalls.home(world, claim.farm(), claim.stall())) : null;
        var core = GuardianCores.record(player);
        var home = core != null && !core.destroyed ? core.drakePedestal : null;
        return home != null && home.getDimension().equals(world.getRegistryKey()) ? home : null;
    }
    /** Read-only guide eligibility; the saved account remains the assignment/payment authority. */
    public static UUID workCart(ServerPlayerEntity player) {
        var data = account(player);
        return data != null && data.cart != null && !FarmDiscipline.escaped(player) && !data.freedomPaid && data.paidDay < day(player.getServerWorld())
                && workTime(player.getWorld()) && DrakeGolem.is(player) && !player.isCreative() && !player.isDisconnected()
                && data.binding.equals(FarmEquipment.collar(player)) && data.binding.world().equals(player.getWorld().getRegistryKey())
                && !FarmCommands.automatic(player) && !PlayerControl.active(player) && PlayerControl.available(player)
                && !FarmCommands.ritualActive(player) ? data.cart : null;
    }
    private static void tickPlayer(ServerPlayerEntity player) {
        var old = account(player);
        if (old != null && old.freedomPaid) { finishFreedom(player, old); return; }
        var binding = FarmEquipment.collar(player); var claim = FarmStalls.claim(player);
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || player.isDisconnected() || !DrakeGolem.is(player) || FarmDiscipline.escaped(player)
                || binding == null || claim == null || !binding.world().equals(player.getWorld().getRegistryKey())
                || !binding.farm().equals(claim.farm()) || RuneboundGuardian.state(player).detached) { interrupt(player); return; }
        tick(player, enroll(player, binding, claim.stall()));
    }
    public static void tick(DrakeWorkerEntity worker) {
        if (worker.farm() == null || !(worker.getWorld() instanceof ServerWorld world)) return;
        tick(worker, enroll(worker, new FarmEquipment.Binding(world.getRegistryKey(), worker.farm()), 0));
    }
    private static void tick(LivingEntity worker, FarmLaborData data) {
        var world = (ServerWorld)worker.getWorld(); var state = FarmConversionState.get(world.getServer());
        if (!worker.isAlive() || worker.isRemoved() || worker.hasVehicle()) { interrupt(worker); return; }
        if (worker.age % 200 == 0) FarmStores.provision(world, data.binding.farm());
        if (Math.floorMod(world.getTimeOfDay(), TICKS_PER_IN_GAME_DAY) >= 12000) bill(worker, data);
        if (worker instanceof ServerPlayerEntity player) {
            if (data.commandRequested && (FarmEquipment.command(player) || FarmCommands.request(player))) {
                data.commandRequested = false; dirty(player);
            }
            if (state.admissions.containsKey(player.getUuid()) || FarmCommands.ritualActive(player)) {
                interrupt(worker); return;
            }
        } else if (worker instanceof DrakeWorkerEntity nativeWorker) {
            nativeWorker.commandCollar(data.nativeCommand); nativeWorker.eyeless(data.nativeEyeless);
        }
        if (data.run != null) {
            data.run.tick();
            if (data.run.status() == sscextras.events.NpcEvent.Status.FINISHED) { data.run = null; data.nextAttempt = Math.max(data.nextAttempt, world.getTime() + 40); }
            return;
        }
        if (world.getTime() < data.nextAttempt) return;
        data.nextAttempt = world.getTime() + 40;
        if (DrakeOutpostOwnership.get(world.getServer()).assignments().owner(worker.getUuid()) != null) return;
        if (worker instanceof ServerPlayerEntity player && (PlayerControl.active(player) || player.hasPassengers())) return;
        boolean service = data.commandRequested || data.blindingRequested;
        boolean automaticPlayer = worker instanceof ServerPlayerEntity player && FarmCommands.automatic(player);
        boolean manual = worker instanceof ServerPlayerEntity && !automaticPlayer;
        if (!service && manual && resting(worker)) return;
        boolean manualWork = manual && (((CartTowing.State)worker).sscExtras$towedCart() != null
                || FarmFields.nearPlot(world, data.binding.farm(), worker.getPos()) != null);
        boolean duty = worker instanceof ServerPlayerEntity ? workTime(world) && !needsCharge(worker) || manualWork
                : workTime(world) && energy(worker) >= 85;
        if (manual && (data.phase == FarmLaborData.Phase.PARK || data.phase == FarmLaborData.Phase.REST) && !resting(worker))
            data.phase = FarmLaborData.Phase.READY;
        if (data.phase == FarmLaborData.Phase.REST && data.shiftDay < day(world)) {
            data.phase = FarmLaborData.Phase.READY; data.waypoint = 0;
            data.unproductiveFields = 0; data.workedThisPass = false;
            data.field = (data.field + 1) % FarmPlots.unlocked(world, data.binding.farm()); state.markDirty();
        }
        if (data.phase == FarmLaborData.Phase.REST && duty && (automaticPlayer || data.waypoint < FarmFields.field(world, data.binding.farm(), data.field).route(data.binding.farm()).size()))
            data.phase = FarmLaborData.Phase.READY;
        if (!service && (data.phase == FarmLaborData.Phase.READY && !duty || data.phase == FarmLaborData.Phase.REST)) {
            // A collar also returns a worker who leaves the pedestal outside their shift.
            if (!autonomous(worker) || resting(worker)) return;
            data.phase = FarmLaborData.Phase.PARK;
        }
        var candidates = FarmConversions.residents(world, data.binding.farm());
        candidates.sort(Comparator.comparing((VillagerEntity farmer) -> manualWork && farmer.isSleeping())
                .thenComparingDouble(farmer -> farmer.squaredDistanceTo(worker)));
        for (var farmer : candidates) {
            if (farmer.isSleeping() && !service && !manualWork || farmer.getTarget() != null || farmer.getCustomer() != null
                    || DrakeOutpostOwnership.get(world.getServer()).assignments().owner(farmer.getUuid()) != null) continue;
            var run = FarmRoutine.start(worker, farmer, data);
            if (run != null) { data.run = run; break; }
        }
    }
    public static boolean autonomous(LivingEntity worker) { return worker instanceof DrakeWorkerEntity || worker instanceof ServerPlayerEntity p && FarmCommands.automatic(p); }
    public static boolean resting(LivingEntity worker) {
        if (worker instanceof DrakeWorkerEntity nativeWorker) return nativeWorker.resting();
        var body = worker instanceof ServerPlayerEntity p ? DrakeGolemBody.get(p) : null; return body != null && body.resting();
    }
    public static double energy(LivingEntity worker) {
        var golem = Golem.of(worker);
        return golem == null ? 0 : golem.energy();
    }
    static boolean needsCharge(LivingEntity worker) {
        var golem = Golem.of(worker);
        return golem != null && (worker instanceof ServerPlayerEntity ? golem.energyFraction() < .20 : golem.energy() <= 35);
    }
    public static boolean eyeless(LivingEntity worker) {
        return worker instanceof DrakeWorkerEntity nativeWorker ? nativeWorker.eyeless() : DrakeGolemBody.get((ServerPlayerEntity)worker).eyeless();
    }
    public static void interrupt(LivingEntity worker) {
        var data = account(worker); if (data != null && data.run != null) { data.run.finish(); data.run = null; }
    }
    public static void dirty(LivingEntity worker) { FarmConversionState.get(worker.getServer()).markDirty(); }
    public static void hint(LivingEntity worker, String key, Object... args) {
        if (worker instanceof ServerPlayerEntity player) FarmText.chat(player, key, args);
    }
    /** A supervised automatic cart can carry starter wheat alongside the seed for its assigned plot. */
    public static Item plantingSeed(CartEntity cart) {
        if (!(cart.hauler() instanceof ServerPlayerEntity player) || cart.handLed()) return null;
        var data = account(player);
        if (data == null || data.run == null || data.phase != FarmLaborData.Phase.WORK
                || !cart.getUuid().equals(data.cart) || !FarmCommands.automatic(player)) return null;
        return FarmFields.field(player.getServerWorld(), data.binding.farm(), data.field).seed();
    }
    public static boolean authorizedHarvest(ServerPlayerEntity player, BlockPos pos, net.minecraft.block.BlockState broken) {
        if (CartFarming.ripeCrop(broken) == null) return false;
        var binding = FarmEquipment.collar(player);
        if (binding == null || !DrakeGolem.is(player) || !binding.world().equals(player.getWorld().getRegistryKey())
                || FarmDiscipline.escaped(player) || FarmFields.at(player.getServerWorld(), binding.farm(), pos) == null) return false;
        var implement = CartFarming.activeCart(player, pos);
        return !FarmCommands.automatic(player) || implement != null && implement.hauler() == player;
    }
    private static void harvested(CartEntity cart, BlockPos crop, List<ItemStack> gained) {
        var worker = cart.hauler(); var data = worker == null ? null : account(worker);
        if (data == null || cart.handLed() || !data.binding.world().equals(cart.getWorld().getRegistryKey())) return;
        var field = FarmFields.at((ServerWorld)cart.getWorld(), data.binding.farm(), crop); if (field == null) return;
        if (!cart.getUuid().equals(data.cart)) {
            if (!(worker instanceof ServerPlayerEntity player) || !accountEligible(player) || autonomous(player)
                    || !data.harvest.isEmpty() || otherCartAssignments(player).anyMatch(cart.getUuid()::equals)) return;
            interrupt(player);
            data.cart = cart.getUuid(); data.phase = FarmLaborData.Phase.WORK; data.nextAttempt = 0;
            cart.addCommandTag(FarmStores.cartTag(data.binding.farm()));
        }
        data.departed = true;
        for (var stack : gained) if (FarmProduce.units(stack.getItem()) > 0) {
            var item = Registries.ITEM.getId(stack.getItem());
            data.harvest.merge(item, stack.getCount(), (old, count) -> Math.min(1000000, old + count));
        }
        dirty(worker);
    }
    public static void wages(LivingEntity worker, FarmLaborData data, FarmProduce produce) {
        settle(worker, data, produce, true);
    }
    static void collectCart(LivingEntity worker, VillagerEntity farmer, CartEntity cart, FarmLaborData data) {
        boolean manual = !autonomous(worker);
        var produce = FarmStores.collect(farmer, cart, data, manual);
        if (manual) settle(worker, data, produce, false);
        else {
            wages(worker, data, produce);
            claimWages(worker, data, data.unclaimedWages);
        }
    }
    static void handInAtBay(ServerPlayerEntity player, VillagerEntity farmer) {
        var data = account(player);
        if (!accountEligible(player) || data.cart == null || autonomous(player)) return;
        var world = player.getServerWorld();
        if (world.getEntity(data.cart) instanceof CartEntity cart && (!cart.hitched() || cart.hauler() == player)
                && FarmFields.atBay(world, data.binding.farm(), data.stall, cart.getPos())
                && player.squaredDistanceTo(cart) <= 100 && FarmStores.needsUnload(cart, data)) collectCart(player, farmer, cart, data);
    }
    static void recordDelivery(LivingEntity worker, FarmLaborData data, int count) {
        long today = day((ServerWorld)worker.getWorld());
        if (data.deliveryDay != today) { data.deliveryDay = today; data.delivered = 0; }
        data.delivered += count;
        dirty(worker);
    }
    private static void settle(LivingEntity worker, FarmLaborData data, FarmProduce produce, boolean payNow) {
        if (produce.count() == 0) return;
        long units = (long)data.remainder + produce.units();
        int earned = (int)(units / FarmProduce.unitsPerEmerald());
        data.remainder = (int)(units % FarmProduce.unitsPerEmerald());
        recordDelivery(worker, data, produce.count());
        if (earned <= 0) return;
        if (payNow) {
            credit(worker, data, earned);
            hint(worker, "wages", produce.count(), earned);
        } else {
            data.unclaimedWages = (int)Math.min(Integer.MAX_VALUE, (long)data.unclaimedWages + earned);
            hint(worker, "wages_ready", earned);
        }
    }
    static int claimWages(LivingEntity worker, FarmLaborData data, int limit) {
        int earned = Math.min(limit, data.unclaimedWages);
        if (earned > 0) {
            data.unclaimedWages -= earned;
            dirty(worker);
            credit(worker, data, earned);
        }
        return earned;
    }
    /** Shared payout into the native player inventory or the worker's existing account. */
    public static void credit(LivingEntity worker, FarmLaborData data, int earned) {
        if (earned <= 0) return;
        if (worker instanceof ServerPlayerEntity player) {
            for (int left = earned; left > 0; left -= 64) player.getInventory().offerOrDrop(new ItemStack(Items.EMERALD, Math.min(64, left)));
            player.getInventory().markDirty(); player.currentScreenHandler.sendContentUpdates();
        } else if (data != null) { data.nativeEmeralds = (int)Math.min(Integer.MAX_VALUE, (long)data.nativeEmeralds + earned); dirty(worker); }
    }
    public static int balance(LivingEntity worker, FarmLaborData data) {
        return worker instanceof ServerPlayerEntity player ? player.getInventory().count(Items.EMERALD) : data.nativeEmeralds;
    }
    /** Shared server debit for wages, services and land/seed purchases. Negative requests never credit money. */
    public static boolean pay(LivingEntity worker, FarmLaborData data, int amount) {
        if (amount < 0 || !(worker instanceof ServerPlayerEntity) && data == null) return false;
        if (balance(worker, data) < amount) return false;
        if (worker instanceof ServerPlayerEntity player) {
            Inventories.remove(player.getInventory(), stack -> stack.isOf(Items.EMERALD), amount, false);
            player.getInventory().markDirty(); player.currentScreenHandler.sendContentUpdates();
        } else { data.nativeEmeralds -= amount; dirty(worker); }
        return true;
    }
    /** Assess one deadline per observed day. Only autonomous workers authorize a wallet debit here. */
    public static void bill(LivingEntity worker, FarmLaborData data) {
        long today = day((ServerWorld)worker.getWorld());
        if (data == null || data.feeDay >= today || !upkeepDue(worker, data)) return;
        data.feeDay = today;
        if (autonomous(worker) && payUpkeep(worker, data)) return;
        if (FarmWorkConfig.electricity() > 0) {
            if (worker instanceof ServerPlayerEntity player) FarmDiscipline.offence(player, data.binding.farm());
            else {
                data.nativeOffences = Math.min(FarmWorkConfig.offences(), data.nativeOffences + 1);
                if (data.nativeOffences >= FarmWorkConfig.offences()) data.commandRequested = !data.nativeCommand;
            }
            hint(worker, "electricity_unpaid", FarmWorkConfig.electricity());
        }
        dirty(worker);
    }
    /** Explicit payment can settle a failed bill, but cannot pay twice or charge an earlier day. */
    public static boolean upkeepDue(LivingEntity worker, FarmLaborData data) {
        long today = day((ServerWorld)worker.getWorld());
        return data != null && !data.freedomPaid && data.paidDay < today && data.feeDay <= today;
    }
    public static boolean payUpkeep(LivingEntity worker, FarmLaborData data) {
        if (!upkeepDue(worker, data) || !pay(worker, data, FarmWorkConfig.electricity())) return false;
        data.feeDay = data.paidDay = day((ServerWorld)worker.getWorld());
        hint(worker, "electricity_paid", FarmWorkConfig.electricity()); goodDay(worker, data); dirty(worker); return true;
    }
    public static void returned(LivingEntity worker, FarmLaborData data) {
        data.returnedDay = day((ServerWorld)worker.getWorld());
        if (autonomous(worker) && data.deliveryDay == data.returnedDay && data.delivered > 0) bill(worker, data);
        goodDay(worker, data); dirty(worker);
    }
    private static void goodDay(LivingEntity worker, FarmLaborData data) {
        long today = day((ServerWorld)worker.getWorld());
        if (data.goodDay >= today || data.paidDay != today) return;
        data.goodDay = today; data.goodDays = Math.min(1000000, data.goodDays + 1);
        hint(worker, "workday", data.goodDays, FarmWorkConfig.workDays());
        if (data.goodDays >= FarmWorkConfig.workDays() && !eyeless(worker)) data.blindingRequested = true;
    }
    public static void commandDue(ServerPlayerEntity player, FarmSite farm) {
        var binding = FarmEquipment.collar(player); if (binding == null || !binding.farm().equals(farm)) return;
        var claim = FarmStalls.claim(player); var data = enroll(player, binding, claim == null ? 1 : claim.stall());
        data.commandRequested = !FarmEquipment.command(player); dirty(player);
    }
    private static VillagerEntity nearbyFarmer(ServerPlayerEntity player, FarmLaborData data) {
        var farmer = FarmMarket.nearby(player);
        return farmer != null && data.binding.farm().equals(FarmStorage.data(farmer).farm) ? farmer : null;
    }
    public static boolean accountEligible(ServerPlayerEntity player) {
        var data = account(player);
        var claim = FarmStalls.claim(player);
        return data != null && DrakeGolem.is(player) && player.isAlive() && !player.isSpectator() && !player.isCreative()
                && !FarmDiscipline.escaped(player) && data.binding.world().equals(player.getWorld().getRegistryKey())
                && (data.binding.equals(FarmEquipment.collar(player))
                    || claim != null && claim.farm().equals(data.binding.farm()) && claim.world().equals(data.binding.world()));
    }
    private static boolean requested(ServerPlayerEntity player, FarmLaborData data, String choice) {
        return choice.equals("command") && (FarmEquipment.command(player) || data.commandRequested
                    || FarmCommands.collar(player).getOrCreateNbt().getBoolean("FarmCommandRequested") || FarmCommands.ritualActive(player))
                || choice.equals("blinding") && (eyeless(player) || data.blindingRequested
                    || FarmConversionState.get(player.getServer()).admissions.containsKey(player.getUuid()))
                || choice.equals("freedom") && data.freedomPaid;
    }
    public static int redemptionCost(ServerPlayerEntity player, String choice) {
        var data = account(player); if (data == null) return -1;
        return switch (choice) {
            case "freedom" -> FarmWorkConfig.freedom(); case "command" -> FarmWorkConfig.command();
            case "blinding" -> data.goodDays >= FarmWorkConfig.workDays() ? 0 : FarmWorkConfig.blinding();
            default -> -1;
        };
    }
    public static boolean canRedeem(ServerPlayerEntity player, VillagerEntity farmer, String choice) {
        return accountEligible(player) && FarmMarket.valid(player, farmer) && !requested(player, account(player), choice)
                && redemptionCost(player, choice) >= 0;
    }
    public static int redeem(ServerPlayerEntity player, String choice) {
        return redeem(player, choice, FarmMarket.nearby(player));
    }
    public static int redeem(ServerPlayerEntity player, String choice, VillagerEntity farmer) {
        var data = account(player);
        if (!accountEligible(player)) { hint(player, "no_account"); return 0; }
        if (!FarmMarket.valid(player, farmer)) { hint(player, "speak_to_farmer"); return 0; }
        if (requested(player, data, choice)) { hint(player, "already_requested"); return 0; }
        int cost = redemptionCost(player, choice);
        if (cost < 0) return 0;
        if (!pay(player, data, cost)) { hint(player, "cannot_afford", cost); return 0; }
        switch (choice) {
            case "freedom" -> data.freedomPaid = true;
            case "command" -> data.commandRequested = true;
            case "blinding" -> data.blindingRequested = true;
        }
        dirty(player); interrupt(player); data.nextAttempt = 0;
        if (data.freedomPaid) finishFreedom(player, data);
        else hint(player, choice.equals("command") ? "command_bought" : "blinding_bought", cost);
        return 1;
    }
    private static void finishFreedom(ServerPlayerEntity player, FarmLaborData data) {
        if (!player.isAlive() || player.isSpectator() || !data.binding.world().equals(player.getWorld().getRegistryKey())) return;
        var farmer = nearbyFarmer(player, data); if (farmer == null) return;
        interrupt(player); FarmCommands.stop(player); var state = FarmConversionState.get(player.getServer());
        var admission = state.admissions.remove(player.getUuid()); if (admission != null && admission.run != null) admission.run.finish();
        if (!FarmEquipment.release(player, data.binding, FarmStorage.data(farmer)::take)) { state.markDirty(); return; }
        claimWages(player, data, data.unclaimedWages);
        if (data.cart != null && player.getServerWorld().getEntity(data.cart) instanceof CartEntity cart && cart.hauler() == player) cart.unhitch(false);
        var body = DrakeGolemBody.get(player);
        if (body != null && body.resting()) body.toggleStatue();
        sscextras.entities.guardian.GuardianCores.setFarmRelease(player, true);
        FarmStalls.release(player, data.binding);
        FarmStalls.syncName(player);
        for (var guardian : player.getWorld().getEntitiesByClass(GuardianShellEntity.class, data.binding.farm().area().expand(32),
                guard -> data.binding.farm().equals(guard.farm()))) guardian.clearOffender(player.getUuid());
        state.labor.remove(player.getUuid()); state.markDirty(); hint(player, "freedom");
    }
    public static void register() {
        CartFarming.HARVEST.register(FarmLabor::harvested);
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            var event = DrakeOutpostOwnership.get(world.getServer()).assignments().owner(entity.getUuid());
            if (event instanceof FarmRoutine routine) routine.finish();
            if (entity instanceof CartEntity && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()) {
                var state = FarmConversionState.get(world.getServer());
                for (var data : state.labor.values()) if (entity.getUuid().equals(data.cart)) {
                    data.cart = null; data.reportedCart = null; data.harvest.clear(); data.phase = FarmLaborData.Phase.READY;
                    state.markDirty();
                }
            }
        });
    }
}
