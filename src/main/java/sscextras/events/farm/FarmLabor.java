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
        long today = day((ServerWorld)worker.getWorld());
        if (data != null && data.enrollmentDay == Long.MIN_VALUE && data.feeDay == Long.MIN_VALUE && data.paidDay == Long.MIN_VALUE) {
            // A never-billed legacy account may still have a dated shift, harvest or return.
            data.enrollmentDay = today;
            for (long workDay : new long[]{data.shiftDay, data.deliveryDay, data.returnedDay})
                if (workDay != Long.MIN_VALUE) data.enrollmentDay = Math.min(data.enrollmentDay, workDay);
            state.markDirty();
        }
        if (data == null || !data.binding.equals(binding)) {
            if (data != null && data.run != null) data.run.finish();
            var old = data;
            data = new FarmLaborData(); data.binding = binding; data.stall = stall;
            data.enrollmentDay = today;
            if (old != null && worker instanceof ServerPlayerEntity) {
                data.enrollmentDay = old.enrollmentDay;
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
        var binding = FarmEquipment.collar(player); var claim = FarmStalls.claim(player);
        var worn = binding != null || player.age % 20 != 0 ? binding : FarmEquipment.cuffs(player);
        if (worn != null && FarmCommunity.abandoned(player.getServer(), worn)) { releaseAbandoned(player, worn); return; }
        if (old != null && old.freedomPaid) {
            if (!FarmCommunity.abandoned(player.getServer(), old.binding)) finishFreedom(player, old);
            return;
        }
        if (!eligibleWorker(player, binding, claim)) { interrupt(player); return; }
        tick(player, enroll(player, binding, claim.stall()));
    }
    private static boolean eligibleWorker(ServerPlayerEntity player, FarmEquipment.Binding binding, FarmStalls.Claim claim) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator() && !player.isDisconnected()
                && DrakeGolem.is(player) && !FarmDiscipline.escaped(player) && !RuneboundGuardian.state(player).detached
                && binding != null && claim != null && binding.world().equals(player.getWorld().getRegistryKey())
                && binding.farm().equals(claim.farm());
    }
    public static void tick(DrakeWorkerEntity worker) {
        if (worker.farm() == null || !(worker.getWorld() instanceof ServerWorld world)) return;
        if (FarmCommunity.abandoned(world, worker.farm())) { freeNative(worker); return; }
        var claim = FarmConversionState.get(world.getServer()).stalls.get(worker.getUuid());
        tick(worker, enroll(worker, new FarmEquipment.Binding(world.getRegistryKey(), worker.farm()), claim == null ? 0 : claim.stall()));
    }
    static void freeNative(DrakeWorkerEntity worker) {
        freeNative(worker, worker::dropStack);
    }
    public static void freeNative(DrakeWorkerEntity worker, java.util.function.Consumer<ItemStack> payout) {
        interrupt(worker);
        var state = FarmConversionState.get(worker.getServer());
        releaseNativeStall(worker);
        var account = state.labor.remove(worker.getUuid());
        if (account != null) {
            for (long left = (long)account.nativeEmeralds + account.unclaimedWages; left > 0; left -= 64)
                payout.accept(new ItemStack(Items.EMERALD, (int)Math.min(64, left)));
            state.markDirty();
        }
        var cart = ((CartTowing.State)(LivingEntity)worker).sscExtras$towedCart();
        if (cart != null) cart.unhitch(false);
        worker.leaveFarm();
    }
    private static void releaseNativeStall(DrakeWorkerEntity worker) {
        var claim = FarmConversionState.get(worker.getServer()).stalls.get(worker.getUuid());
        if (claim != null) FarmStalls.release(worker.getServer(), worker.getUuid(), new FarmEquipment.Binding(claim.world(), claim.farm()));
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
            nativeWorker.commandCollar(data.nativeCommand);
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
        var golem = Golem.of(worker);
        return golem != null && golem.eyeless();
    }
    /** A manual change supersedes only the eye service. Keep wages, work and unrelated admissions. */
    public static void cancelEyeService(LivingEntity worker) {
        var state = FarmConversionState.get(worker.getServer());
        var data = state.labor.get(worker.getUuid());
        if (data != null && data.blindingRequested) {
            data.blindingRequested = false;
            state.markDirty();
        }
        var admission = state.admissions.get(worker.getUuid());
        if (admission != null && admission.blinding && admission.service) {
            if (admission.run != null) admission.run.finish();
            state.admissions.remove(worker.getUuid());
            state.markDirty();
        }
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
    private static long lastDusk(long time) {
        return Math.floorDiv(time, TICKS_PER_IN_GAME_DAY) - (Math.floorMod(time, TICKS_PER_IN_GAME_DAY) < 12000 ? 1 : 0);
    }
    /** Settle the dusks crossed by a world clock change for workers present for that change. */
    public static void timeAdvanced(ServerWorld world, long before, long after) {
        if (after <= before) return;
        long last = lastDusk(after);
        long first = lastDusk(before) + 1;
        if (first > last) return;
        var accounts = FarmConversionState.get(world.getServer()).labor;
        for (var entry : accounts.entrySet()) {
            var data = entry.getValue();
            if (!data.binding.world().equals(world.getRegistryKey()) || !data.upkeepStarted(last) || data.feeDay >= last) continue;
            var entity = world.getEntity(entry.getKey());
            if (!(entity instanceof LivingEntity worker) || !worker.isAlive() || worker.isRemoved() || worker.hasVehicle()) continue;
            if (worker instanceof ServerPlayerEntity player) {
                var binding = FarmEquipment.collar(player);
                if (!data.binding.equals(binding) || !eligibleWorker(player, binding, FarmStalls.claim(player))) continue;
            } else if (!(worker instanceof DrakeWorkerEntity nativeWorker) || !data.binding.farm().equals(nativeWorker.farm())
                    || !world.shouldTickEntity(worker.getBlockPos())) continue;
            bill(worker, data, first, last);
        }
    }
    /** An explicit early deadline and the ordinary dusk tick use the same dated transaction. */
    public static void bill(LivingEntity worker, FarmLaborData data) {
        long today = day((ServerWorld)worker.getWorld());
        bill(worker, data, today, today);
    }
    private static void bill(LivingEntity worker, FarmLaborData data, long first, long last) {
        if (data == null || !data.upkeepStarted(last)) return;
        long closed = Math.max(data.enrollmentDay, Math.max(data.feeDay, data.paidDay));
        if (closed >= last) return;
        first = Math.max(first, closed + 1);
        long due = last - first + 1;
        int fee = FarmWorkConfig.electricity();
        long paid = 0;
        if (autonomous(worker)) {
            long affordable = fee == 0 ? due : Math.min(due, balance(worker, data) / fee);
            if (affordable > 0 && payDays(worker, data, first, affordable)) paid = affordable;
        }
        long missed = due - paid;
        data.feeDay = last;
        if (missed > 0 && fee > 0) {
            if (worker instanceof ServerPlayerEntity player) FarmDiscipline.offences(player, data.binding.farm(), missed);
            else {
                data.nativeOffences = (int)Math.min(FarmWorkConfig.offences(), data.nativeOffences + missed);
                if (data.nativeOffences >= FarmWorkConfig.offences()) data.commandRequested = !data.nativeCommand;
            }
            if (missed == 1) hint(worker, "electricity_unpaid", fee);
            else hint(worker, "electricity_unpaid_days", missed);
        }
        dirty(worker);
    }
    /** Explicit payment can settle a missed deadline once billing has started. */
    public static boolean upkeepDue(LivingEntity worker, FarmLaborData data) {
        long today = day((ServerWorld)worker.getWorld());
        return data != null && data.upkeepStarted(today) && data.paidDay < today && data.feeDay <= today;
    }
    public static boolean payUpkeep(LivingEntity worker, FarmLaborData data) {
        return upkeepDue(worker, data) && payDays(worker, data, day((ServerWorld)worker.getWorld()), 1);
    }
    private static boolean payDays(LivingEntity worker, FarmLaborData data, long first, long count) {
        int total = Math.toIntExact(count * FarmWorkConfig.electricity());
        if (!pay(worker, data, total)) return false;
        data.feeDay = data.paidDay = first + count - 1;
        hint(worker, "electricity_paid", total);
        goodDays(worker, data, first); dirty(worker); return true;
    }
    public static void returned(LivingEntity worker, FarmLaborData data) {
        data.returnedDay = day((ServerWorld)worker.getWorld());
        if (autonomous(worker) && data.deliveryDay == data.returnedDay && data.delivered > 0) bill(worker, data);
        if (data.paidDay == data.returnedDay) goodDays(worker, data, data.returnedDay);
        dirty(worker);
    }
    private static void goodDays(LivingEntity worker, FarmLaborData data, long firstPaid) {
        long earned = data.paidDay - Math.max(data.goodDay, firstPaid - 1);
        if (earned <= 0) return;
        int previous = data.goodDays, threshold = FarmWorkConfig.workDays();
        data.goodDay = data.paidDay; data.goodDays = (int)Math.min(1000000, data.goodDays + earned);
        hint(worker, "workday", data.goodDays, threshold);
        // Earn the service once. Later paydays must not undo a player's unsealing.
        if (previous < threshold && data.goodDays >= threshold && !eyeless(worker)) data.blindingRequested = true;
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
        if (release(player, data.binding, FarmStorage.data(farmer)::take)) hint(player, "freedom");
    }
    static boolean releaseAbandoned(ServerPlayerEntity player, FarmEquipment.Binding binding) {
        if (!player.isAlive()) return false;
        var other = account(player);
        var claim = FarmStalls.claim(player);
        if (other != null && !binding.equals(other.binding) || claim != null
                && (!binding.world().equals(claim.world()) || !binding.farm().equals(claim.farm())))
            return FarmEquipment.release(player, binding, stack -> player.dropItem(stack, false));
        return release(player, binding, stack -> player.dropItem(stack, false));
    }
    private static boolean release(ServerPlayerEntity player, FarmEquipment.Binding binding, java.util.function.Consumer<ItemStack> equipment) {
        if (!FarmEquipment.release(player, binding, equipment)) return false;
        if (DrakeGolem.is(player) || GuardianCores.record(player) != null) GuardianCores.setFarmRelease(player, true);
        unregister(player, binding);
        return true;
    }
    static void unregister(ServerPlayerEntity player, FarmEquipment.Binding binding) {
        var state = FarmConversionState.get(player.getServer());
        var admission = state.admissions.get(player.getUuid());
        if (admission != null && binding.world().equals(admission.world) && binding.farm().equals(admission.farm)) {
            state.admissions.remove(player.getUuid()); if (admission.run != null) admission.run.finish();
        }
        var data = account(player);
        if (data != null && binding.equals(data.binding)) {
            interrupt(player);
            claimWages(player, data, data.unclaimedWages);
            var cart = ((CartTowing.State)player).sscExtras$towedCart();
            if (cart != null && cart.getUuid().equals(data.cart)) cart.unhitch(false);
            state.labor.remove(player.getUuid());
        }
        FarmCommands.stop(player);
        var body = DrakeGolemBody.get(player);
        if (body != null && body.resting()) body.toggleStatue();
        FarmStalls.release(player, binding);
        FarmStalls.syncName(player);
        if (binding.world().equals(player.getWorld().getRegistryKey())) FarmProtection.clearAlert(player, binding.farm());
        state.markDirty();
    }
    public static void register() {
        CartFarming.HARVEST.register(FarmLabor::harvested);
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (!(entity instanceof DrakeWorkerEntity worker)) return;
            var data = account(worker);
            if (data == null || !data.legacyNativeEyeless) return;
            worker.eyeless(true);
            data.legacyNativeEyeless = false;
            dirty(worker);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            var event = DrakeOutpostOwnership.get(world.getServer()).assignments().owner(entity.getUuid());
            if (event instanceof FarmRoutine routine) routine.finish();
            if (entity instanceof DrakeWorkerEntity worker && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy())
                releaseNativeStall(worker);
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
