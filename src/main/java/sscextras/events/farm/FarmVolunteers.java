package sscextras.events.farm;

import sscextras.entities.player.SscForms;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.blocks.pedestal.CursedPedestalBlockEntity;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.blocks.pedestal.PedestalFitting;
import sscextras.entities.drakes.DrakeFaction;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.drakes.MountMerchantForms;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.entities.petrification.Petrification;
import sscextras.entities.player.PlayerControl;
import sscextras.entities.player.PlayerMind;
import sscextras.entities.player.SscTransforms;
import sscextras.entities.player.bodymorph.MoldedDrake;
import sscextras.events.VillagerWork;
import sscextras.events.drakes.DrakeLeashing;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.items.farm.FarmEquipment;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.items.trainer.TrainerLoot;
import sscextras.items.trainer.TrainingSetKind;
import sscextras.structures.farm.DrakeFarmLayout;
import sscextras.structures.farm.FarmChamber;
import sscextras.structures.farm.FarmStalls;

/** Read the visitor's actual body and start the selected course through the existing farm admission. */
public final class FarmVolunteers {
    private static final int SIGHT_RANGE = 16;
    public enum Visitor {
        OTHER, ORIGINAL, GROWING_DRAKE, PERMANENT_DRAKE, MISSING_MOLDS, FITTED_MORPH, COMPLETE_MORPH, GOLEM, ENROLLED, GUARDIAN;

        public boolean canVolunteer() {
            return this != OTHER && this != ENROLLED;
        }
    }
    public enum Faction { VISITOR, VILLAGE, ILLAGER }
    private FarmVolunteers() { }

    public static Visitor visitor(ServerPlayerEntity player) {
        if (FarmConversionState.get(player.getServer()).admissions.containsKey(player.getUuid())
                || FarmEquipment.collar(player) != null
                || DrakeGolem.is(player) && FarmStalls.claim(player) != null) return Visitor.ENROLLED;
        if (DrakeGolem.is(player)) return Visitor.GOLEM;
        if (RuneboundGuardian.stage(player) == 3 && GuardianCores.canExtract(player)) return Visitor.GUARDIAN;
        if (MoldedDrake.complete(player)) return Visitor.COMPLETE_MORPH;
        if (MoldedDrake.active(player))
            return PedestalFitting.fullyFitted(player) ? Visitor.FITTED_MORPH : Visitor.MISSING_MOLDS;
        int stage = EarthenDrake.stage(player);
        if (stage >= 0) return stage == 3 ? Visitor.PERMANENT_DRAKE : Visitor.GROWING_DRAKE;
        var form = FormUtils.getPlayerForm(player);
        return SscForms.isOriginal(form)
                ? Visitor.ORIGINAL : Visitor.OTHER;
    }
    public static Faction faction(ServerPlayerEntity player) {
        if (MountMerchantForms.villageFaction(player)) return Faction.VILLAGE;
        return MountMerchantForms.familiar(player) || DrakeFaction.friendly(player) ? Faction.ILLAGER : Faction.VISITOR;
    }
    public static boolean accept(ServerPlayerEntity player, VillagerEntity farmer, Visitor offered, boolean trial) {
        if (!FarmMarket.valid(player, farmer) || farmer.getCustomer() != player || !offered.canVolunteer()
                || offered != visitor(player) || trial && offered != Visitor.ORIGINAL || PlayerControl.active(player)) return false;
        return start(player, farmer, offered, trial, false);
    }
    public static boolean needsHandler(ServerPlayerEntity player) {
        if (player.isCreative() || player.isSpectator() || FarmCommands.clarity(player)) return false;
        if (DrakeGolem.is(player)) return FarmCommands.automatic(player);
        return DrakeFeralization.mindRestricted(player) && (EarthenDrake.stage(player) >= 0 || MoldedDrake.active(player));
    }
    private static boolean awaitingIntake(ServerPlayerEntity player) {
        if (!needsHandler(player)) return false;
        var core = GuardianCores.record(player);
        return core == null || !core.releasedFromFarm;
    }
    public static void notice(ServerPlayerEntity player) {
        if (FarmDiscipline.escaped(player)) {
            var owners = DrakeOutpostOwnership.get(player.getServer()).assignments();
            if (owners.owner(player.getUuid()) != null) return;
            var farmer = FarmMarket.nearby(player, SIGHT_RANGE, f -> FarmStorage.data(f).farm.contains(player.getBlockPos())
                    && FarmStorage.data(f).farm.contains(f.getBlockPos()) && owners.owner(f.getUuid()) == null
                    && VillagerWork.canCarryProp(f));
            if (farmer != null && FarmProtection.reclaim(player, farmer) && FarmDiscipline.escaped(player))
                FarmConversions.hint(player, "escapee_spotted");
            return;
        }
        if (!awaitingIntake(player) || FarmEquipment.collar(player) != null
                || FarmConversionState.get(player.getServer()).admissions.containsKey(player.getUuid())) return;
        var owners = DrakeOutpostOwnership.get(player.getServer()).assignments();
        if (owners.owner(player.getUuid()) != null) return;
        var farmer = FarmMarket.nearby(player, SIGHT_RANGE, f -> owners.owner(f.getUuid()) == null
                && !FarmDiscipline.belongsElsewhere(player, FarmStorage.data(f).farm)
                && FarmStorage.data(f).farm.contains(f.getBlockPos()) && VillagerWork.canCarryProp(f));
        if (farmer != null) takeIn(player, farmer);
    }
    static boolean takeIn(ServerPlayerEntity player, VillagerEntity farmer) {
        if (!FarmMarket.inSight(player, farmer, SIGHT_RANGE) || !awaitingIntake(player) || !DrakeFeralization.canYieldToHandler(player)) return false;
        var offered = visitor(player);
        var account = FarmLabor.account(player);
        var claim = FarmStalls.claim(player);
        var farm = FarmStorage.data(farmer).farm;
        if (offered == Visitor.ENROLLED || account != null && account.freedomPaid
                || claim != null && !(claim.world().equals(player.getWorld().getRegistryKey()) && claim.farm().equals(farm))) return false;
        if (!start(player, farmer, offered, false, true)) return false;
        DrakeFeralization.yieldToHandler(player);
        return true;
    }
    private static boolean start(ServerPlayerEntity player, VillagerEntity farmer, Visitor offered, boolean trial, boolean wandering) {
        if (player.isCreative() || !PlayerControl.available(player) || DrakeLeashing.attached(player)
                || Petrification.stone(player) || SscTransforms.transforming(player) || !VillagerWork.canCarryProp(farmer)) return false;
        var world = player.getServerWorld();
        var farm = FarmStorage.data(farmer).farm;
        var owners = DrakeOutpostOwnership.get(player.getServer()).assignments();
        var repair = offered == Visitor.GUARDIAN ? RuneboundGuardian.state(player).repair : null;
        var playerJob = owners.owner(player.getUuid());
        var farmerJob = owners.owner(farmer.getUuid());
        if (farm == null || !farm.contains(farmer.getBlockPos()) || !wandering && !farm.contains(player.getBlockPos())
                || playerJob != null && playerJob != repair || farmerJob != null && farmerJob != repair) return false;
        boolean outside = !farm.contains(player.getBlockPos());
        if (offered == Visitor.COMPLETE_MORPH || offered == Visitor.PERMANENT_DRAKE) {
            if (!FarmChamber.available(player, farm, null)) return false;
            player.closeHandledScreen(); // The ritual can now reserve this farmer as its guide.
            if (!FarmConversions.beginChamber(player, farm, farmer.getUuid())) return false;
            FarmProtection.clearAlert(player, farm);
            return true;
        }
        var data = new FarmConversionState.Admission();
        data.farm = farm;
        data.world = world.getRegistryKey();
        data.caretaker = farmer.getUuid();
        data.collecting = outside;
        data.permanentDrake = offered == Visitor.GROWING_DRAKE;
        data.pedestalTrial = trial;
        if (offered == Visitor.GOLEM) {
            var places = FarmStalls.available(player, farm);
            if (places.isEmpty() || !GuardianEquipment.hasSlots(player)) return false;
            data.housing = wandering ? FarmConversionState.Housing.STRAY : FarmConversionState.Housing.VOLUNTEER;
            data.intakePedestal = places.get(0);
        } else if (offered == Visitor.GUARDIAN) {
            if (!FarmStorage.canStoreBody(farmer)) return false;
            var model = FarmStalls.spareModel(player, farm, farmer);
            if (model == null) return false;
            data.intakePedestal = model.home();
            data.drakeModel = model.shell().getUuid();
            if (repair != null) sscextras.events.guardian.GuardianVillages.stopRepair(player);
        } else if (trial) {
            BlockPos home = FarmStalls.home(world, farm, DrakeFarmLayout.WORKER_HOMES.length - 1);
            if (!PlayerMind.enabled(player) || !FarmStalls.vacant(player, farm, home, null)
                    || !(world.getBlockEntity(home) instanceof CursedPedestalBlockEntity station)
                    || station.captive() != null || !CursedPedestalBlockEntity.eligible(player)) return false;
            data.intakePedestal = home;
        } else if (offered == Visitor.ORIGINAL || offered == Visitor.MISSING_MOLDS) {
            var missing = PedestalFitting.missing(player);
            if (!missing.stream().allMatch(ItemStack::isEmpty)
                    && !TrainerLoot.canEquipFromMob(player, TrainingSetKind.DRAKE, missing)) return false;
            data.intakePedestal = FarmStalls.available(player, farm).stream()
                    .filter(pos -> world.getBlockState(pos).isOf(DrakePedestal.BLOCK)).findFirst().orElse(null);
            if (data.intakePedestal == null) return false;
        }
        // Step one is the existing walk into the pen. A pedestal intake reaches step zero on arrival.
        data.trainingStep = data.intakePedestal == null ? 1 : 0;
        var fitting = new FarmFittingEvent(player, data);
        if (!fitting.acceptVolunteer(farmer)) { fitting.finish(); return false; }
        var state = FarmConversionState.get(player.getServer());
        data.run = fitting;
        state.admissions.put(player.getUuid(), data);
        state.markDirty();
        FarmProtection.clearAlert(player, farm);
        player.closeHandledScreen();
        if (data.housing == FarmConversionState.Housing.STRAY && !outside && farmer.squaredDistanceTo(player) <= 4) {
            fitting.tick();
            if (fitting.admissionEnded()) state.admissions.remove(player.getUuid());
        }
        return true;
    }
    static boolean enrollGolem(ServerPlayerEntity player, VillagerEntity farmer, BlockPos home) {
        var farm = FarmStorage.data(farmer).farm;
        if (!houseGolem(player, farm, home, FarmStorage.data(farmer)::take)) return false;
        farmer.swingHand(net.minecraft.util.Hand.MAIN_HAND);
        return true;
    }
    static void houseRecoveredGolem(ServerPlayerEntity player, VillagerEntity farmer, BlockPos home) {
        GuardianCores.designateDrake(player);
        if (enrollGolem(player, farmer, home)) {
            FarmLabor.meetFarmer(player, farmer);
            return;
        }
        // The soul already occupies its body. Retry housing through the existing saved intake.
        var state = FarmConversionState.get(player.getServer());
        var intake = new FarmConversionState.Admission();
        intake.farm = FarmStorage.data(farmer).farm; intake.world = player.getWorld().getRegistryKey();
        intake.intakePedestal = home; intake.caretaker = farmer.getUuid();
        intake.housing = FarmConversionState.Housing.STRAY; intake.trainingStep = 0;
        state.admissions.put(player.getUuid(), intake); state.markDirty();
    }
    static boolean houseGolem(ServerPlayerEntity player, sscextras.structures.farm.FarmSite farm, BlockPos home,
            java.util.function.Consumer<ItemStack> displaced) {
        var state = FarmConversionState.get(player.getServer());
        var old = state.admissions.get(player.getUuid());
        boolean escaped = old != null && old.escaped;
        var priorClaim = FarmStalls.claim(player);
        if ((!escaped && FarmDiscipline.belongsElsewhere(player, farm)) || !GuardianEquipment.hasSlots(player)
                || !FarmStalls.assign(player, farm, home)) return false;
        if (!FarmEquipment.fit(player, farm, escaped ? new FarmEquipment.Binding(old.world, old.farm) : null, displaced)) {
            if (escaped || priorClaim == null) FarmStalls.release(player, new FarmEquipment.Binding(player.getWorld().getRegistryKey(), farm));
            return false;
        }
        if (escaped) {
            state.admissions.remove(player.getUuid());
            state.markDirty();
        }
        FarmStalls.syncName(player);
        return true;
    }
}
