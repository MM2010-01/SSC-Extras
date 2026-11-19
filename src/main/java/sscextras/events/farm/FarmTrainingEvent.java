package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import sscextras.entities.player.bodymorph.*;
import sscextras.entities.drakes.*;
import sscextras.events.*;
import sscextras.entities.player.PlayerConsumption;
import sscextras.items.trainer.*;
import sscextras.items.morph.Clawthorn;
import sscextras.events.drakes.DrakeOutpostOwnership;

/** Physical detention and preparation; anatomy/effects advance through their existing native owners. */
final class FarmTrainingEvent extends AssignedNpcEvent {
    private final ServerPlayerEntity player;
    private final FarmConversionState.Admission admission;
    private VillagerEntity farmer;
    private int actionTicks;
    private ItemStack meal = ItemStack.EMPTY;
    private FarmStorage.Destination destination;
    private long nextStorage;
    FarmTrainingEvent(ServerPlayerEntity player, FarmConversionState.Admission admission) {
        this.player = player; this.admission = admission;
    }
    static boolean ready(ServerPlayerEntity player) {
        return EarthenDrake.stage(player) >= 2 || MoldedDrake.complete(player);
    }
    void tick() {
        if (farmer == null || !farmer.isAlive() || farmer.isRemoved() || farmer.getWorld() != player.getWorld()) {
            if (farmer != null) { VillagerWork.releaseWorker(farmer); releaseParticipant(farmer.getUuid()); }
            farmer = null; actionTicks = 0; meal = ItemStack.EMPTY; destination = null;
            var candidates = FarmConversions.residents(player.getServerWorld(), admission.farm);
            candidates.sort(Comparator.comparingInt(v -> v.getUuid().equals(admission.caretaker) ? 0 : 1));
            for (var candidate : candidates) if (reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),
                    List.of(player.getUuid(), candidate.getUuid()))) {
                farmer = candidate; admission.caretaker = farmer.getUuid(); FarmConversionState.get(player.getServer()).markDirty(); break;
            }
            if (farmer == null) return;
        }
        resume();
        farmer.addCommandTag("ssc_extras_guardian_worker"); farmer.wakeUp();
        if (destination != null && storeCargo()) return;
        if (!admission.confiscated) {
            if (!closeEnough()) { actionTicks = 0; return; }
            if (++actionTicks < 40) return;
            FarmStorage.confiscate(player, farmer); admission.confiscated = true; actionTicks = 0;
            farmer.swingHand(Hand.MAIN_HAND); FarmConversions.hint(player, "confiscated");
            FarmConversionState.get(player.getServer()).markDirty();
        }
        if (ready(player)) {
            // Finished molds leave the body before chamber entry, through the same verified removal API.
            if (!closeEnough()) return;
            if (!removeTrainingSet(player, farmer)) return;
            if (storeCargo()) return;
            admission.ritual = new sscextras.events.rituals.RitualProgress();
            FarmConversionState.get(player.getServer()).markDirty(); finish(); return;
        }
        if (storeCargo()) return;
        if (!closeEnough() || sscextras.entities.player.SscTransforms.transforming(player) || player.isUsingItem()) {
            actionTicks = 0; meal = ItemStack.EMPTY; return;
        }
        if (EarthenDrake.stage(player) < 0 && !hasSet()) {
            var pieces = TrainingSetKind.DRAKE.pieces();
            VillagerWork.prop(farmer, pieces.get(Math.min(pieces.size() - 1, actionTicks / 20)).item());
            if (++actionTicks % 20 == 0) farmer.swingHand(Hand.MAIN_HAND);
            if (actionTicks < pieces.size() * 20) return;
            actionTicks = 0;
            var supply = TrainingSetKind.DRAKE.createStacks();
            // Only fit missing pieces, preserving the player's existing molds and progress.
            for (int i = 0; i < supply.size(); i++) {
                var piece = pieces.get(i);
                if (piece.item().complete(player, piece.location())
                        || piece.item().equipped(player).stream().anyMatch(w -> w.location().equals(piece.location()))) supply.set(i, ItemStack.EMPTY);
            }
            if (TrainerLoot.equipFromMob(player, TrainingSetKind.DRAKE, supply, FarmStorage.data(farmer)::take))
                FarmConversions.hint(player, "molds");
            VillagerWork.clearProp(farmer); return;
        }
        if (meal.isEmpty()) {
            if (EarthenDrake.stage(player) >= 0) {
                if (player.getWorld().getTime() < admission.nextCatalyst) return;
                meal = new ItemStack(net.onixary.shapeShifterCurseFabric.items.RegCustomItem.CATALYST);
            } else if (!player.hasStatusEffect(MorphTraining.MORPHABLE)
                    || player.getStatusEffect(MorphTraining.MORPHABLE).getDuration() <= 80) meal = MorphTraining.potion(Items.POTION);
            else if (Claws.GROWING.canGrow(player) && !player.hasStatusEffect(Claws.GROWING)) meal = Clawthorn.ITEM.getDefaultStack();
            else { VillagerWork.clearProp(farmer); return; }
            actionTicks = 0; VillagerWork.prop(farmer, meal);
        }
        PlayerConsumption.chew(player, meal, ++actionTicks);
        if (actionTicks < 60) return;
        serve(player, farmer, meal, admission);
        farmer.swingHand(Hand.MAIN_HAND); meal = ItemStack.EMPTY; actionTicks = 0;
        VillagerWork.clearProp(farmer); FarmConversionState.get(player.getServer()).markDirty();
    }
    /** Commit one timed farm serving through its native item owner; keep the remainder in farmer custody. */
    static void serve(ServerPlayerEntity player, VillagerEntity farmer, ItemStack meal, FarmConversionState.Admission admission) {
        if (meal.isOf(Clawthorn.ITEM)) Clawthorn.ITEM.feedGrowth(farmer, player, meal);
        else {
            boolean catalyst = meal.isOf(net.onixary.shapeShifterCurseFabric.items.RegCustomItem.CATALYST);
            var remainder = meal.copyWithCount(1).finishUsing(player.getWorld(), player);
            FarmStorage.data(farmer).take(remainder);
            if (catalyst) admission.nextCatalyst = player.getWorld().getTime() + 60;
        }
    }
    private boolean hasSet() {
        return TrainingSetKind.DRAKE.pieces().stream().allMatch(piece -> piece.item().complete(player, piece.location())
                || piece.item().equipped(player).stream().anyMatch(worn -> worn.location().equals(piece.location())));
    }
    private boolean closeEnough() {
        return admission.farm.approachTrainee(farmer, player, .8);
    }
    static boolean removeTrainingSet(ServerPlayerEntity player, VillagerEntity farmer) {
        for (var piece : TrainingSetKind.DRAKE.pieces()) for (var worn : piece.item().equipped(player))
            if (worn.location().equals(piece.location()) && !piece.item().release(player, worn, FarmStorage.data(farmer)::take)) return false;
        return true;
    }
    private boolean storeCargo() {
        if (!meal.isEmpty() || FarmStorage.data(farmer).cargo.isEmpty()) return false;
        if (destination == null) {
            if (player.getWorld().getTime() < nextStorage) return false;
            destination = FarmStorage.destination(farmer);
            if (destination == null) { nextStorage = player.getWorld().getTime() + 1200; return false; }
        }
        // Close the same pen entrance after a feeding/cargo trip has crossed it.
        if (!FarmConversions.detained(farmer,admission.farm) && FarmConversions.detained(player,admission.farm))
            for (var gate:admission.farm.waitingGates()) VillagerWork.closeGate(farmer,gate);
        if (!VillagerWork.walk(farmer, destination.stand(), .85, true)) return true;
        FarmStorage.deliver(farmer, destination); destination = null;
        // Try another chest next tick after a partial delivery; empty cargo ends the delivery.
        return !FarmStorage.data(farmer).cargo.isEmpty();
    }
    @Override protected void releaseParticipants() {
        if (farmer != null && owns(farmer.getUuid())) VillagerWork.releaseWorker(farmer);
    }
}
