package sscextras.events.farm;

import java.util.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.entities.drakes.*;
import sscextras.events.*;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.blocks.pedestal.PedestalFitting;
import sscextras.entities.player.*;
import sscextras.events.rituals.RitualView;
import sscextras.items.trainer.*;
import sscextras.entities.player.bodymorph.*;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.items.morph.Stretchers;
import sscextras.structures.farm.FarmSite;
import sscextras.entities.player.training.TrainerMorphs;
import sscextras.events.drakes.DrakeLeashing;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.structures.farm.FarmStalls;

/** Sequential physical fitting on the claimed slab, followed by a native guided walk into detention. */
public final class FarmFittingEvent extends AssignedNpcEvent {
    public static final net.minecraft.util.Identifier CONTROL=sscextras.entities.golem.DrakeGolem.id("farm_fitting");
    private final ServerPlayerEntity player;
    private final FarmConversionState.Admission data;
    private VillagerEntity farmer;
    private PedestalFitting fitting;
    private LeashEscortEvent escort;
    private BlockPos pen;
    private boolean penGatesOpen, cancelled, leavingPen;
    private static final int SETTLING_TICKS=20*20;
    public FarmFittingEvent(ServerPlayerEntity player,FarmConversionState.Admission data){this.player=player;this.data=data;}
    boolean cancelled(){return cancelled;}
    private void cancel(){cancelled=true;FarmConversions.hint(player,"escort_blocked");finish();}
    public void tick(){
        var claim=FarmStalls.claim(player);var world=player.getServerWorld();
        if(claim==null||!claim.farm().equals(data.farm)||!claim.world().equals(world.getRegistryKey())){cancel();return;}
        var home=FarmStalls.home(world,data.farm,claim.stall());
        if(!world.isChunkLoaded(home)||!DrakePedestal.intact(world,home)){cancel();return;}
        var table=DrakeOutpostOwnership.get(player.getServer()).assignments();
        if(!reserve(table,List.of(player.getUuid(),GuardianPedestal.reservation(world,home))))return;
        if(!worker()){releaseHold();pause();return;}
        if(data.trainingStep==1){escort(home);return;}
        if(data.trainingStep==0){
            var center=DrakePedestal.position(home,world.getBlockState(home));
            if(player.squaredDistanceTo(center)>4){cancel();return;}
            if(fitting==null)fitting=new PedestalFitting(player,CONTROL,this);
            boolean starting=!fitting.active();
            if(!fitting.hold(home,data.fittingAction,0,false))return;
            if(starting)FarmConversions.hint(player,"pedestal_hold");
        }
        if(fitting==null||!fitting.extended())return;
        var facing=world.getBlockState(home).get(DrakePedestal.FACING);
        var forward=new Vec3d(facing.getOffsetX(),0,facing.getOffsetZ());
        var side=new Vec3d(-forward.z,0,forward.x);
        boolean left=(data.fittingAction&1)==0;
        double reach=data.fittingAction<4?(data.fittingAction<2?.65:-.5):data.fittingAction==6?-.65:.65;
        var work=data.fittingAction>=7?player.getPos().add(forward.multiply(1.6))
                :player.getPos().add(side.multiply(left?1.7:-1.7)).add(forward.multiply(reach));
        var station=VillagerWork.safeStation(farmer,work,box->{
            var feet=new Vec3d((box.minX+box.maxX)/2,box.minY,(box.minZ+box.maxZ)/2);
            return feet.squaredDistanceTo(player.getPos())<=6.25&&!box.intersects(player.getBoundingBox().contract(.05))
                    &&world.raycast(new net.minecraft.world.RaycastContext(feet.add(0,farmer.getStandingEyeHeight(),0),
                        player.getEyePos(),net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                        net.minecraft.world.RaycastContext.FluidHandling.NONE,farmer)).getType()==net.minecraft.util.hit.HitResult.Type.MISS;
        });
        if(station==null||farmer.squaredDistanceTo(station)>1.44||!farmer.canSee(player)){
            if(station!=null)VillagerWork.walk(farmer,station,.8,true);return;
        }
        farmer.getNavigation().stop();farmer.getLookControl().lookAt(player.getX()+forward.x*reach,player.getY()+.5,player.getZ()+forward.z*reach);
        if(!data.confiscated){FarmStorage.confiscate(player,farmer);data.confiscated=true;FarmConversions.hint(player,"confiscated");}
        if(EarthenDrake.stage(player)>=0){releaseToEscort();return;}
        if(data.fittingAction>=7){settle();return;}
        int index=PedestalFitting.pieceIndex(data.fittingAction);
        var piece=TrainingSetKind.DRAKE.pieces().get(index);
        VillagerWork.prop(farmer,piece.item());
        if(++data.fittingTicks%20==0)farmer.swingHand(Hand.MAIN_HAND);
        if(data.fittingTicks>=60){
            // Hand/foot molds are native paired accessories; visibly fit each limb before committing its pair.
            boolean pairFirst=data.fittingAction==0||data.fittingAction==2;
            if(!PedestalFitting.fit(player,data.fittingAction,FarmStorage.data(farmer)::take)){data.fittingTicks=60;return;}
            world.playSound(null,player.getBlockPos(),net.minecraft.sound.SoundEvents.ITEM_ARMOR_EQUIP_IRON,
                    net.minecraft.sound.SoundCategory.PLAYERS,.7f,1);
            if (!pairFirst) {
                if (data.fittingAction == 1 || data.fittingAction == 3) FarmConversions.hint(player,"fitting_"+(data.fittingAction-1));
                FarmConversions.hint(player,"fitting_"+data.fittingAction);
            }
            data.fittingAction++;data.fittingTicks=0;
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
                FarmTrainingEvent.serve(player,farmer,potion,data);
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
        if(farmer!=null&&(!farmer.isAlive()||farmer.isRemoved()||farmer.getWorld()!=player.getWorld())){
            releaseHold();
            VillagerWork.releaseWorker(farmer);releaseParticipant(farmer.getUuid());farmer=null;
        }
        if(farmer==null){
            var candidates=FarmConversions.residents(player.getServerWorld(),data.farm);
            candidates.sort(Comparator.comparingDouble(v->v.getUuid().equals(data.caretaker)?-1:v.squaredDistanceTo(player)));
            for(var candidate:candidates)if(reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),List.of(candidate.getUuid()))){farmer=candidate;data.caretaker=farmer.getUuid();dirty();break;}
        }
        if(farmer==null)return false;resume();farmer.addCommandTag("ssc_extras_guardian_worker");farmer.wakeUp();return true;
    }
    private void escort(BlockPos home){
        if (leavingPen || FarmConversions.detained(player,data.farm)
                && player.getBoundingBox().maxZ < data.farm.waitingGates().get(1).getZ()-.1) {
            if (!leavingPen) { releaseHold(); leavingPen=true; }
            if (!VillagerWork.walk(farmer,data.farm.waitingApproach(),.8,VillagerWork.Recovery.NONE)) return;
            for (var gate:data.farm.waitingGates()) if (!VillagerWork.closeGate(farmer,gate)) return;
            data.trainingStep=2;FarmConversions.hint(player,"mud_training");dirty();finish();return;
        }
        var world=player.getServerWorld();
        if(pen==null||!data.farm.waitingClear(world,pen,player,this)){
            releaseHold();if(pen!=null)releaseParticipant(GuardianPedestal.reservation(world,pen));pen=null;
            var places=data.farm.waitingPlaces();places.sort(Comparator.comparingDouble(pos->Vec3d.ofBottomCenter(pos).squaredDistanceTo(data.farm.waitingApproach())));
            for(var pos:places)if(data.farm.waitingClear(world,pos,player,this)
                    &&reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),List.of(GuardianPedestal.reservation(world,pos)))){pen=pos;break;}
            if(pen==null)return;
        }
        var target=FarmSite.waitingPosition(world,pen);
        if (escort == null) {
            if(farmer.squaredDistanceTo(player)>4||!farmer.canSee(player)){VillagerWork.walk(farmer,player.getPos(),.8,true);return;}
            if (!DrakeLeashing.attachEscort(player,farmer,this)) return;
            escort=LeashEscortEvent.start(farmer,player,target,this);
            if(escort==null){releaseHold();return;}
            FarmConversions.hint(player,"escort_leashed");
        }
        if (!escort.valid()) { cancel(); return; }
        VillagerWork.prop(farmer,Items.LEAD);
        if (DrakeLeashing.recoveryDestination(player,farmer)!=null) {
            FarmConversions.hint(player,"escort_wait");escort.move(null,.8,false);return;
        }
        for(var gate:FarmStalls.exitGates(world,home))if(!world.getBlockState(gate).get(net.minecraft.block.FenceGateBlock.OPEN)){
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
        escort.move(target.add(0,0,-1.8),.8,false);
    }
    private void dirty(){FarmConversionState.get(player.getServer()).markDirty();}
    private void releaseHold(){
        DrakeLeashing.detachEscort(player,this);
        if(fitting!=null)fitting.close();fitting=null;
        if(escort!=null)escort.finish();escort=null;
    }
    @Override protected void releaseParticipants(){releaseHold();if(farmer!=null&&owns(farmer.getUuid()))VillagerWork.releaseWorker(farmer);}
}
