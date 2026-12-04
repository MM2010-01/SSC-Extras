package sscextras.events.farm;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.entities.drakes.*;
import sscextras.events.*;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.blocks.pedestal.PedestalFitting;
import sscextras.blocks.pedestal.CursedPedestalBlockEntity;
import sscextras.entities.player.*;
import sscextras.events.rituals.RitualView;
import sscextras.items.trainer.*;
import sscextras.entities.player.bodymorph.*;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.items.morph.Stretchers;
import sscextras.items.goggles.HypnoGoggles;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.items.farm.FarmEquipment;
import sscextras.structures.farm.FarmSite;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.events.drakes.DrakeLeashing;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.structures.farm.FarmStalls;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.entities.golem.DrakeGolemBody;
import sscextras.events.farm.FarmConversionState.Housing;
import sscextras.items.statue.StatueCrates;

/** Sequential physical fitting on the claimed slab, followed by a native guided walk into detention. */
public final class FarmFittingEvent extends AssignedNpcEvent {
    public static final net.minecraft.util.Identifier CONTROL=sscextras.entities.golem.DrakeGolem.id("farm_fitting");
    private final ServerPlayerEntity player;
    private final FarmConversionState.Admission data;
    private VillagerEntity farmer;
    private PedestalFitting fitting;
    private LeashEscortEvent escort;
    private final FarmMeal arrivalMeal = new FarmMeal();
    private BlockPos pen;
    private boolean penGatesOpen, admissionEnded, leavingPen, atIntake;
    static final int GOGGLES = 9; // Saved actions 7 and 8 are the potion and settling hold.
    private static final int SETTLING_TICKS=20*20;
    public FarmFittingEvent(ServerPlayerEntity player,FarmConversionState.Admission data){this.player=player;this.data=data;}
    boolean admissionEnded(){return admissionEnded;}
    private void cancel(){admissionEnded=true;FarmConversions.hint(player,"escort_blocked");finish();}
    boolean acceptVolunteer(VillagerEntity guide) {
        var table = DrakeOutpostOwnership.get(player.getServer()).assignments();
        var participants = new ArrayList<>(List.of(player.getUuid(), guide.getUuid()));
        var home = data.intakePedestal;
        if (home != null) participants.add(GuardianPedestal.reservation(player.getServerWorld(), home));
        if (data.drakeModel != null) participants.add(data.drakeModel);
        if (!reserve(table, participants)) return false;
        if (home == null && !reservePen()) return false;
        if (home != null && !data.pedestalTrial && data.drakeModel == null && data.housing == Housing.NONE && !FarmStalls.assign(player, data.farm, home)) return false;
        farmer = guide;
        return true;
    }
    public void tick(){
        if (data.intakePedestal == null && data.drakeModel == null && data.housing == Housing.NONE
                && FarmConversions.toChamber(player, data.farm)
                && FarmConversions.beginChamber(player, data.farm)) return;
        var world=player.getServerWorld();
        var claim=FarmStalls.claim(player);
        var home=data.intakePedestal;
        if (data.housing != Housing.NONE && home != null && !world.isChunkLoaded(home)) return;
        if (data.housing == Housing.POWER_THEFT && home != null && !DrakePedestal.intact(world, home)) {
            releaseHold();
            releaseParticipant(GuardianPedestal.reservation(world, home));
            data.intakePedestal = null;
            home = null;
            atIntake = false;
            dirty();
        }
        if (data.housing == Housing.POWER_THEFT && home == null) {
            if (world.getTime() % 20 != 0) return;
            home = FarmStalls.available(player, data.farm).stream().findFirst().orElse(null);
            if (home == null) return;
            data.intakePedestal = home;
            dirty();
        }
        if(home==null && (data.trainingStep!=1 || data.confiscated) && claim!=null && claim.farm().equals(data.farm) && claim.world().equals(world.getRegistryKey()))
            home=FarmStalls.home(world,data.farm,claim.stall());
        if (home == null && data.trainingStep != 1
                || home != null && (!world.isChunkLoaded(home) || !DrakePedestal.intact(world, home))) { cancel(); return; }
        var table=DrakeOutpostOwnership.get(player.getServer()).assignments();
        if(!reserve(table,home==null?List.of(player.getUuid()):List.of(player.getUuid(),GuardianPedestal.reservation(world,home))))return;
        if (data.drakeModel != null && !reserve(table, List.of(data.drakeModel))) return;
        if (data.drakeModel != null && data.body != null && !reserve(table, List.of(data.body))) return;
        if (!worker()) {
            releaseHold();
            if (data.housing == Housing.POWER_THEFT) {
                // A Guardian can still bring the offender in while every farmer is busy.
                releaseParticipant(player.getUuid());
                releaseParticipant(GuardianPedestal.reservation(world, home));
            }
            pause();
            return;
        }
        if (data.drakeModel != null) { switchModel(home); return; }
        if (data.housing != Housing.NONE) { houseGolem(home); return; }
        if(data.intakePedestal!=null){intake(home);return;}
        if(data.trainingStep==1){escort(home);return;}
        if(data.trainingStep==0){
            var center=DrakePedestal.position(home,world.getBlockState(home));
            if(player.squaredDistanceTo(center)>4){cancel();return;}
            // A Guardian can deliver a native Drake to this same slab. Its wide body
            // cannot use the mold-fitting stations, even if the farmer can reach it.
            if (EarthenDrake.stage(player) >= 0) {
                if (fitting != null) releaseHold();
                if (!data.farm.approachTrainee(farmer, player, .8)) return;
                confiscate();
                releaseToEscort();
                return;
            }
            if (!Stretchers.originalBody(player) || MoldedDrake.anatomyComplete(player)) { cancel(); return; }
            if(fitting==null)fitting=new PedestalFitting(player,CONTROL,this);
            boolean starting=!fitting.active();
            if(!fitting.hold(home,data.fittingAction,0,false))return;
            if(starting)FarmConversions.hint(player,"pedestal_hold");
        }
        if(fitting==null||!fitting.extended())return;
        while (PedestalFitting.present(player, data.fittingAction)) {
            advancePiece();
            dirty();
        }
        var contact = approachFittingPoint(home);
        if (contact == null) return;
        farmer.getLookControl().lookAt(contact);
        confiscate();
        if(data.fittingAction==GOGGLES){fitGoggles();return;}
        if(data.fittingAction>=7){settle();return;}
        int index=PedestalFitting.pieceIndex(data.fittingAction);
        var piece=TrainingSetKind.DRAKE.pieces().get(index);
        VillagerWork.prop(farmer,piece.item());
        if(++data.fittingTicks%20==0)farmer.swingHand(Hand.MAIN_HAND);
        if(data.fittingTicks>=60){
            // Hand/foot molds are native paired accessories; visibly fit each limb before committing its pair.
            int fitted = data.fittingAction;
            if(!PedestalFitting.fit(player,fitted,FarmStorage.data(farmer)::take)){data.fittingTicks=60;return;}
            world.playSound(null,contact.x,contact.y,contact.z,net.minecraft.sound.SoundEvents.ITEM_ARMOR_EQUIP_IRON,
                    net.minecraft.sound.SoundCategory.PLAYERS,.7f,1);
            advancePiece();
            FarmPresentation.fitting(player, FarmPresentation.fitting(player), data.fittingAction, 0, false);
            FarmConversions.hint(player, "fitting_" + fitted);
        }
        dirty();
    }
    private void confiscate() {
        if (data.confiscated) return;
        FarmStorage.confiscate(player, farmer);
        data.confiscated = true;
        FarmConversions.hint(player, "confiscated");
        dirty();
    }
    /** The pedestal fixes body yaw, so both the work station and the contact use the wearer's facing. */
    private Vec3d approachFittingPoint(BlockPos home) {
        var world = player.getServerWorld();
        var facing = world.getBlockState(home).get(DrakePedestal.FACING);
        var forward = Vec3d.of(facing.getVector());
        int action = data.fittingAction;
        boolean limb = action < 4;
        var flank = switch (action) {
            case 0, 2, 5 -> facing.rotateYCounterclockwise(); // Left hand, left foot, snout.
            default -> facing.rotateYClockwise();
        };
        var side = Vec3d.of(flank.getVector());
        double reach = switch (action) {
            case 2, 3 -> -.5;
            case 6 -> -.65;
            default -> .65;
        };
        var origin = player.getPos();
        var work = action >= 7 ? origin.add(forward.multiply(1.6))
                : origin.add(forward.multiply(reach)).add(side.multiply(limb ? 1.3 : 1.7));
        var contact = limb ? origin.add(side.multiply(.4)).add(forward.multiply(Math.copySign(.4, reach))).add(0, .3, 0)
                : origin.add(forward.multiply(reach)).add(0, .5, 0);
        Predicate<Box> allowed = box -> {
            var feet = new Vec3d((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
            var offset = feet.subtract(origin);
            if (limb && (offset.dotProduct(side) <= .25 || offset.dotProduct(forward) * reach <= 0
                    || feet.subtract(contact).horizontalLengthSquared() > 1.44)) return false;
            return offset.lengthSquared() <= 6.25 && !box.intersects(player.getBoundingBox().contract(.05))
                    && world.raycast(new net.minecraft.world.RaycastContext(feet.add(0, farmer.getStandingEyeHeight(), 0),
                        limb ? contact : player.getEyePos(), net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                        net.minecraft.world.RaycastContext.FluidHandling.NONE, farmer)).getType() == net.minecraft.util.hit.HitResult.Type.MISS;
        };
        // The farmer stands beside the raised slab. Request the floor height so
        // safeStation keeps the precise contact offset on a clear stable floor.
        var station = VillagerWork.safeStation(farmer, work.subtract(0, DrakePedestal.HEIGHT, 0), allowed);
        return station != null && VillagerWork.walk(farmer, station, .8, VillagerWork.Recovery.DISTANT, allowed) ? contact : null;
    }
    private void advancePiece() {
        data.fittingTicks = 0;
        if (++data.fittingAction == 7 && needsGoggles()) data.fittingAction = GOGGLES;
    }
    private boolean needsGoggles() {
        return MentalProgression.eligible(player) && PlayerMind.effectiveInt(player).permits(IntLevel.SUB_PAR);
    }
    private void fitGoggles() {
        if (data.fittingTicks == 0) FarmConversions.hint(player, "fitting_smart");
        VillagerWork.prop(farmer, HypnoGoggles.NORMAL);
        if (++data.fittingTicks % 20 == 0) farmer.swingHand(Hand.MAIN_HAND);
        if (data.fittingTicks >= 60) {
            boolean fitted = HypnoGoggles.NORMAL.forceFit(player, HypnoGoggles.Preset.SIMPLE, FarmStorage.data(farmer)::take);
            FarmConversions.hint(player, fitted ? "fitting_simple" : "fitting_visor_blocked");
            if (fitted) FarmConversions.hint(player, "fitting_visor_fastened");
            data.fittingAction = 7;
            data.fittingTicks = 0;
        }
        dirty();
    }
    private void settle(){
        if(data.fittingAction==7){
            var potion=MorphTraining.potion(Items.POTION);VillagerWork.prop(farmer,potion);
            if(data.fittingTicks==0)FarmConversions.hint(player,"fitting_potion");
            PlayerConsumption.chew(player,potion,++data.fittingTicks);
            if(data.fittingTicks%20==0)farmer.swingHand(Hand.MAIN_HAND);
            if(data.fittingTicks>=60){
                FarmMeal.serve(player,farmer,potion,data,"feed_morphable");
                data.fittingAction=8;data.fittingTicks=0;VillagerWork.clearProp(farmer);
                FarmConversions.hint(player,"fitting_warmth");
            }
        }else{
            int ticks=++data.fittingTicks;
            var morph=BodyMorphState.get(player);
            if(ticks==100&&TrainerMorphs.units(player,true)>0)FarmConversions.hint(player,"fitting_paws");
            if(ticks==220&&(morph.progress(BodyParts.NECK,Stretchers.NECK_SHAPE)>0
                    ||morph.progress(BodyParts.FACE,Stretchers.SNOUT_SHAPE)>0))FarmConversions.hint(player,"fitting_stretch");
            if(ticks==340&&morph.progress(BodyParts.TAIL,Stretchers.TAIL_SHAPE)>0)FarmConversions.hint(player,"fitting_spine");
            if(ticks>=SETTLING_TICKS)releaseToEscort();
        }
        dirty();
    }
    private void releaseToEscort(){
        data.trainingStep=1;releaseHold();VillagerWork.clearProp(farmer);FarmConversions.hint(player,"fitting_done");dirty();
    }
    private boolean worker(){
        if(farmer!=null&&(!farmer.isAlive()||farmer.isRemoved()||farmer.getWorld()!=player.getWorld()||farmer.getCustomer()!=null)){
            arrivalMeal.cancel();
            releaseHold();
            VillagerWork.releaseWorker(farmer);releaseParticipant(farmer.getUuid());farmer=null;
        }
        if(farmer==null){
            var candidates=FarmConversions.residents(player.getServerWorld(),data.farm);
            candidates.sort(Comparator.comparingDouble(v->v.getUuid().equals(data.caretaker)?-1:v.squaredDistanceTo(player)));
            var assignments = DrakeOutpostOwnership.get(player.getServer()).assignments();
            for (var candidate : candidates) {
                if (data.drakeModel != null && data.body != null && !FarmStorage.canCarryBody(candidate)) continue;
                boolean freeHand = data.drakeModel == null ? VillagerWork.canCarryProp(candidate)
                        : FarmGolemRitual.handAvailable(candidate, player);
                if (freeHand && reserve(assignments, List.of(candidate.getUuid()))) {
                    farmer = candidate;
                    data.caretaker = farmer.getUuid();
                    dirty();
                    break;
                }
            }
        }
        if(farmer==null)return false;resume();VillagerWork.markWorker(farmer);farmer.wakeUp();return true;
    }
    private void intake(BlockPos home) {
        var world = player.getServerWorld();
        var state = world.getBlockState(home);
        if (!Stretchers.originalBody(player) || data.pedestalTrial != (world.getBlockEntity(home) instanceof CursedPedestalBlockEntity)
                || data.pedestalTrial && !PlayerMind.enabled(player)) { cancel(); return; }
        var center = DrakePedestal.position(home, state);
        var facing = state.get(DrakePedestal.FACING);
        var forward = new Vec3d(facing.getOffsetX(), 0, facing.getOffsetZ());
        if (!walkIntoBay(home, center, facing)) return;
        var room = DrakePedestal.clearance(home, state);
        if (farmer.getBoundingBox().intersects(room)) {
            var stand = VillagerWork.safeStation(farmer, center.add(forward.multiply(2.5)), box -> !box.intersects(room));
            if (stand == null) { cancel(); return; }
            VillagerWork.walk(farmer, stand, .85, VillagerWork.Recovery.NONE);
            return;
        }
        if (DrakePedestal.restPosition(player, home) == null || !FarmStalls.vacant(player, data.farm, home, this)) { cancel(); return; }
        if (data.pedestalTrial) {
            var station = (CursedPedestalBlockEntity)world.getBlockEntity(home);
            var caretaker = farmer.getUuid();
            admissionEnded = true;
            finish(); // The block acquires both reservations on this same server tick.
            if (!station.captureVolunteer(player, caretaker)) FarmConversions.hint(player, "escort_blocked");
        } else {
            data.intakePedestal = null;
            VillagerWork.clearProp(farmer);
            dirty();
        }
    }
    private boolean walkIntoBay(BlockPos home, Vec3d center, Direction facing) {
        if (home.equals(DrakePedestal.beneath(player)) && player.squaredDistanceTo(center) <= 4) {
            if (!atIntake) {
                if (escort == null && !data.farm.approachTrainee(farmer, player, .85)) return false;
                atIntake = true;
                releaseHold();
            }
            return true;
        }
        atIntake = false;
        var body = data.housing == Housing.NONE ? null : DrakeGolemBody.get(player);
        if (body != null && body.resting()) {
            if (!data.farm.approachTrainee(farmer, player, .85) || !body.toggleStatue()) return false;
        }
        if (lead(center) && enterBay(home, facing))
            escort.approach(center.add(-facing.getOffsetX() * 1.2, 0, -facing.getOffsetZ() * 1.2), .85, false);
        return false;
    }
    private void houseGolem(BlockPos home) {
        if (!sscextras.entities.golem.DrakeGolem.is(player)) { cancel(); return; }
        var slab = player.getWorld().getBlockState(home);
        var destination = DrakePedestal.position(home, slab);
        if (data.housing == Housing.STRAY) {
            if (!data.farm.contains(player.getBlockPos())) {
                if (lead(destination)) escort.approach(destination, .85, false);
                return;
            }
            if (!data.farm.approachTrainee(farmer, player, .85)) return;
        } else if (!walkIntoBay(home, destination, slab.get(DrakePedestal.FACING))
                || !FarmStalls.vacant(player, data.farm, home, this)) return;
        releaseHold();
        if (!FarmVolunteers.enrollGolem(player, farmer, home)) return;
        if (data.housing == Housing.POWER_THEFT) {
            FarmDiscipline.recaptured(player, data.farm);
            FarmProtection.clearAlert(player, data.farm);
        }
        admissionEnded = true;
        finish();
    }
    private boolean enterBay(BlockPos home, Direction facing) {
        var world = player.getServerWorld();
        for (var gate : FarmStalls.exitGates(world, home)) {
            if (!world.getBlockState(gate).get(net.minecraft.block.FenceGateBlock.OPEN) && !VillagerWork.openGate(farmer, gate)) {
                escort.move(Vec3d.ofBottomCenter(gate.offset(facing)), .85, false);
                return false;
            }
        }
        return true;
    }
    private void switchModel(BlockPos home) {
        var world = player.getServerWorld();
        if (!data.activated) {
            if (!(world.getEntity(data.drakeModel) instanceof GuardianShellEntity model) || !FarmStalls.emptyModel(model)
                    || !DrakePedestal.clearance(home, world.getBlockState(home)).intersects(model.getBoundingBox())
                    || !FarmStalls.vacant(player, data.farm, home, this)) { cancelSwitch(); return; }
            if (data.body == null) { chiselModel(home, model); return; }
            if (!RuneboundGuardian.state(player).detached) { cancel(); return; }
            if (!(world.getEntity(data.body) instanceof GuardianShellEntity old) || !old.core.isEmpty()
                    || !sscextras.entities.petrification.StatueBodies.packable(old)) { cancel(); return; }
            if (!FarmCoreBearer.recover(player, farmer, data.farm, this)) {
                var core = GuardianCores.record(player);
                var holder = core == null || core.holder == null ? null : world.getEntity(core.holder);
                // A cube taken outside farm custody returns to the ordinary soul-recovery system.
                if (core == null || core.destroyed || core.holder == null || !data.world.equals(core.world)
                        || !data.farm.pursuitRange(Vec3d.ofCenter(core.pos))
                        || holder != null && !(holder instanceof net.minecraft.entity.ItemEntity)
                            && !(holder instanceof VillagerEntity v && data.farm.equals(FarmStorage.data(v).farm))) cancel();
                return;
            }
            if (farmer.squaredDistanceTo(model) > 9 || !farmer.canSee(model)) {
                VillagerWork.walk(farmer, model.getPos(), .85, true); return;
            }
            farmer.getNavigation().stop();
            farmer.getLookControl().lookAt(model);
            if (++data.fittingTicks < 20) return;
            farmer.swingHand(Hand.MAIN_HAND);
            if (!GuardianCores.occupy(player, model, farmer.getMainHandStack())) { cancelSwitch(); return; }
            farmer.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
            GuardianCores.designateDrake(player);
            data.activated = true;
            dirty();
        }
        if (data.body != null && !crateGuardian()) return;
        if (!FarmVolunteers.enrollGolem(player, farmer, home)) return;
        FarmConversions.hint(player, "model_switched");
        admissionEnded = true;
        finish();
    }
    private void chiselModel(BlockPos home, GuardianShellEntity model) {
        if (RuneboundGuardian.stage(player) != 3 || !GuardianCores.canExtract(player) || !FarmStorage.canStoreBody(farmer)) { cancel(); return; }
        if (GuardianEquipment.cuffBinding(player) != null) {
            releaseHold();
            if (!data.farm.approachTrainee(farmer, player, .8)) return;
            if (!GuardianEquipment.remove(player, stack -> stack.isOf(GuardianEquipment.CUFFS) && FarmEquipment.binding(stack) == null,
                    FarmStorage.data(farmer)::take) || GuardianEquipment.confined(player)) { cancel(); return; }
            RuneboundGuardian.state(player).cuffPosition = null;
            farmer.swingHand(Hand.MAIN_HAND);
            farmer.playSound(net.minecraft.sound.SoundEvents.BLOCK_CHAIN_BREAK, .7f, 1);
            FarmText.farmerDialogue(player, "model_uncuff");
            return;
        }
        if (farmer.squaredDistanceTo(model) > 9 || farmer.squaredDistanceTo(player) > 6.25
                || !farmer.canSee(model) || !farmer.canSee(player)) {
            var facing = player.getWorld().getBlockState(home).get(DrakePedestal.FACING);
            var stand = model.getPos().add(facing.getOffsetX() * 1.7, 0, facing.getOffsetZ() * 1.7);
            if (lead(stand) && enterBay(home, facing)) escort.approach(stand, .85, false);
            data.fittingTicks = 0;
            return;
        }
        releaseHold();
        farmer.getNavigation().stop();
        farmer.getLookControl().lookAt(player);
        VillagerWork.prop(farmer, GuardianCores.CHISEL);
        if (!farmer.getMainHandStack().isOf(GuardianCores.CHISEL)) { data.fittingTicks = 0; return; }
        if (data.fittingTicks++ == 0) FarmConversions.hint(player, "model_chisel");
        if (data.fittingTicks < 20) return;
        farmer.swingHand(Hand.MAIN_HAND);
        var old = GuardianCores.extract(player, cube -> FarmCoreBearer.hold(farmer, cube));
        if (old == null) { cancel(); return; }
        data.body = old.getUuid();
        data.fittingTicks = 0;
        dirty();
    }
    private void cancelSwitch() {
        if (data.body != null && !data.activated && FarmCoreBearer.ready(player,farmer)
                && player.getServerWorld().getEntity(data.body) instanceof GuardianShellEntity old
                && old.isAlive() && farmer.squaredDistanceTo(old) <= 9 && farmer.canSee(old)
                && GuardianCores.occupy(player, old, farmer.getMainHandStack())) {
            farmer.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        }
        cancel();
    }
    private boolean crateGuardian() {
        if (!(player.getServerWorld().getEntity(data.body) instanceof GuardianShellEntity old)) return false;
        if ((farmer.squaredDistanceTo(old) > 9 || !farmer.canSee(old)) && !data.farm.approachTrainee(farmer, old, .85)) return false;
        if (!FarmStorage.packBody(farmer, old)) return false;
        FarmStorage.data(farmer).crateChest = FarmStorage.bedroom(farmer);
        data.body = null;
        dirty();
        return true;
    }
    private boolean reservePen() {
        var world=player.getServerWorld();
        if (pen!=null && data.farm.waitingClear(world,pen,player,this)) return true;
        if (pen!=null) {
            releaseHold();
            releaseParticipant(GuardianPedestal.reservation(world,pen));
            pen=null;
        }
        var places=data.farm.waitingPlaces();
        places.sort(Comparator.comparingDouble(pos->Vec3d.ofBottomCenter(pos).squaredDistanceTo(data.farm.waitingApproach())));
        for(var pos:places)if(data.farm.waitingClear(world,pos,player,this)
                &&reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),List.of(GuardianPedestal.reservation(world,pos)))){
            pen=pos;
            return true;
        }
        return false;
    }
    private boolean lead(Vec3d target) {
        if (escort == null) {
            if(!data.farm.approachTrainee(farmer,player,.8)) return false;
            if (!DrakeLeashing.attachEscort(player,farmer,this)) return false;
            escort=LeashEscortEvent.start(farmer,player,target,this);
            if(escort==null){releaseHold();return false;}
            FarmConversions.hint(player,"escort_leashed");
        }
        if (!escort.valid()) { cancel(); return false; }
        VillagerWork.prop(farmer,Items.LEAD);
        if (DrakeLeashing.recoveryDestination(player,farmer)!=null) {
            FarmConversions.hint(player,"escort_wait");escort.move(null,.8,false);return false;
        }
        return true;
    }
    private void escort(BlockPos home){
        if (leavingPen || FarmConversions.detained(player,data.farm)
                && player.getBoundingBox().maxZ < data.farm.waitingGates().get(1).getZ()-.1) {
            if (!leavingPen) { releaseHold(); leavingPen=true; }
            if (FarmConversions.detained(player, data.farm) && arrivalMeal.offerClawthorn(player, farmer, data)) return;
            arrivalMeal.cancel();
            if (!VillagerWork.walk(farmer,data.farm.waitingApproach(),.8,VillagerWork.Recovery.NONE)) return;
            if (!data.farm.closeWaitingGates(farmer)) return;
            data.trainingStep=2;FarmConversions.hint(player,"mud_training");dirty();finish();return;
        }
        var world=player.getServerWorld();
        if(!reservePen())return;
        var target=FarmSite.waitingPosition(world,pen);
        if(!lead(target))return;
        if(home!=null)for(var gate:FarmStalls.exitGates(world,home))if(!world.getBlockState(gate).get(net.minecraft.block.FenceGateBlock.OPEN)){
            if(!VillagerWork.openGate(farmer,gate)){
                var inside=Vec3d.ofBottomCenter(gate.offset(world.getBlockState(home).get(DrakePedestal.FACING).getOpposite()));
                escort.move(inside,.8,false);return;
            }
        }
        if(!penGatesOpen){
            if(farmer.squaredDistanceTo(data.farm.waitingApproach())>1.44){escort.move(data.farm.waitingApproach(),.8,false);return;}
            for(var gate:data.farm.waitingGates())if(world.getBlockState(gate).getBlock() instanceof net.minecraft.block.FenceGateBlock
                    &&!VillagerWork.openGate(farmer,gate))return;
            penGatesOpen=true;
        }
        escort.approach(target.add(0,0,-1.8),.8,false);
    }
    private void dirty(){FarmConversionState.get(player.getServer()).markDirty();}
    private void releaseHold(){
        DrakeLeashing.detachEscort(player,this);
        if(fitting!=null)fitting.close();fitting=null;
        if(escort!=null)escort.finish();escort=null;
    }
    @Override protected void releaseParticipants(){arrivalMeal.cancel();releaseHold();if(farmer!=null&&owns(farmer.getUuid()))VillagerWork.releaseWorker(farmer);}
}
