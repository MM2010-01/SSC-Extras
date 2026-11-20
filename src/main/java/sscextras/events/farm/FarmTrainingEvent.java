package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import sscextras.entities.player.bodymorph.*;
import sscextras.entities.drakes.*;
import sscextras.events.*;
import sscextras.items.trainer.*;
import sscextras.items.morph.Clawthorn;
import sscextras.blocks.pedestal.PedestalFitting;
import net.onixary.shapeShifterCurseFabric.items.RegCustomItem;
import sscextras.events.drakes.DrakeOutpostOwnership;

/** Physical detention and preparation; anatomy/effects advance through their existing native owners. */
final class FarmTrainingEvent extends AssignedNpcEvent {
    private final ServerPlayerEntity player;
    private final FarmConversionState.Admission admission;
    private VillagerEntity farmer;
    private int actionTicks;
    private final FarmMeal meal = new FarmMeal();
    private FarmStorage.Destination destination;
    private long nextStorage;
    FarmTrainingEvent(ServerPlayerEntity player, FarmConversionState.Admission admission) {
        this.player = player; this.admission = admission;
    }
    static boolean ready(ServerPlayerEntity player) {
        return EarthenDrake.stage(player) >= 2 || MoldedDrake.complete(player)
                && (player.hasStatusEffect(Claws.GROWING) || !Claws.GROWING.canGrow(player));
    }
    void tick() {
        if (farmer == null || !farmer.isAlive() || farmer.isRemoved() || farmer.getWorld() != player.getWorld()) {
            if (farmer != null) { meal.cancel(); VillagerWork.releaseWorker(farmer); releaseParticipant(farmer.getUuid()); }
            farmer = null; actionTicks = 0; destination = null;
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
        int drakeStage = EarthenDrake.stage(player);
        if (ready(player) && (!admission.permanentDrake || drakeStage == 3)) {
            if (!meal.sizeForGolem(player, farmer, admission)) return;
            // Finished molds leave the body before chamber entry, through the same verified removal API.
            if (!closeEnough()) return;
            if (!removeTrainingSet(player, farmer)) return;
            if (storeCargo()) return;
            admission.ritual = new sscextras.events.rituals.RitualProgress();
            FarmConversionState.get(player.getServer()).markDirty(); finish(); return;
        }
        if (storeCargo()) return;
        if (!closeEnough() || sscextras.entities.player.SscTransforms.transforming(player) || player.isUsingItem()) {
            actionTicks = 0; meal.cancel(); return;
        }
        if (drakeStage < 0 && !PedestalFitting.fullyFitted(player)) {
            var pieces = TrainingSetKind.DRAKE.pieces();
            VillagerWork.prop(farmer, pieces.get(Math.min(pieces.size() - 1, actionTicks / 20)).item());
            if (++actionTicks % 20 == 0) farmer.swingHand(Hand.MAIN_HAND);
            if (actionTicks < pieces.size() * 20) return;
            actionTicks = 0;
            var supply = PedestalFitting.missing(player);
            if (TrainerLoot.equipFromMob(player, TrainingSetKind.DRAKE, supply, FarmStorage.data(farmer)::take))
                FarmConversions.hint(player, "molds");
            VillagerWork.clearProp(farmer); return;
        }
        if (meal.idle() || meal.sizing()) {
            ItemStack serving;
            if (drakeStage >= 0) {
                if (player.getWorld().getTime() < admission.nextCatalyst) { meal.cancel(); return; }
                serving = new ItemStack(drakeStage == 2 ? RegCustomItem.POWERFUL_CATALYST : RegCustomItem.CATALYST);
            } else if (!player.hasStatusEffect(MorphTraining.MORPHABLE)
                    || player.getStatusEffect(MorphTraining.MORPHABLE).getDuration() <= 80) serving = MorphTraining.potion(Items.POTION);
            else if (Claws.GROWING.canGrow(player) && !player.hasStatusEffect(Claws.GROWING)) serving = Clawthorn.ITEM.getDefaultStack();
            else if (MoldedDrake.active(player)) {
                meal.sizeForGolem(player, farmer, admission);
                return;
            } else { meal.cancel(); VillagerWork.clearProp(farmer); return; }
            meal.start(farmer, serving);
        }
        meal.tick(player, farmer, admission);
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
        if (!meal.idle() || FarmStorage.data(farmer).cargo.isEmpty()) return false;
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
