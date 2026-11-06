package sscextras.farm;

import java.util.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import sscextras.drake.*;
import sscextras.events.*;
import sscextras.golem.DrakePedestal;
import sscextras.guardian.*;
import sscextras.player.*;
import sscextras.rituals.RitualView;
import sscextras.trainer.*;

/** Sequential physical fitting on the claimed slab, followed by a native guided walk into detention. */
public final class FarmFittingEvent extends AssignedNpcEvent {
    public static final net.minecraft.util.Identifier CONTROL=sscextras.golem.DrakeGolem.id("farm_fitting");
    private final ServerPlayerEntity player;
    private final FarmConversionState.Admission data;
    private VillagerEntity farmer;
    private PlayerControl.Handle control;
    private PlayerStance.Request stance;
    private GuardianEscort escort;
    private BlockPos pen;
    private final LeashRecovery recovery=new LeashRecovery();
    private int extend;
    public FarmFittingEvent(ServerPlayerEntity player,FarmConversionState.Admission data){this.player=player;this.data=data;}
    public void tick(){
        var claim=FarmStalls.claim(player);var world=player.getServerWorld();
        if(claim==null||!claim.farm().equals(data.farm)||!claim.world().equals(world.getRegistryKey())){finish();return;}
        var home=data.farm.at(DrakeFarmLayout.WORKER_HOMES[claim.stall()]);
        if(!world.isChunkLoaded(home)||!DrakePedestal.intact(world,home)){finish();return;}
        var table=DrakeOutpostOwnership.get(player.getServer()).assignments();
        if(!reserve(table,List.of(player.getUuid(),GuardianPedestal.reservation(world,home))))return;
        if(data.trainingStep==0){
            var center=DrakePedestal.position(home,world.getBlockState(home));
            if(player.squaredDistanceTo(center)>4){finish();return;}
            if(control==null||!control.active()){
                stance=PlayerStance.request(player,CONTROL,PlayerStance.Stance.QUADRUPEDAL);
                control=PlayerControl.tryStart(player,CONTROL,()->new PlayerBrain(){
                    public net.minecraft.world.World world(){return world;}
                    public Vec3d movement(){return Vec3d.ZERO;}
                    public boolean freeLook(){return true;}
                    public void think(){player.setPosition(center);player.setVelocity(Vec3d.ZERO);player.setOnGround(true);player.fallDistance=0;}
                    public void stop(){}
                },0);
                if(control==null){releaseHold();return;}
                float yaw=world.getBlockState(home).get(DrakePedestal.FACING).asRotation();
                player.setYaw(yaw);player.bodyYaw=player.prevBodyYaw=player.headYaw=player.prevHeadYaw=yaw;
                player.setPosition(center);PlayerControl.syncPosition(player);FarmConversions.hint(player,"pedestal_hold");
            }
            ((FarmPresentation)player).sscExtras$fitting(Math.min(40,++extend)|(data.fittingAction<<8));RitualView.begin(player,this);
        }
        if(!worker())return;
        if(data.trainingStep==1){escort();return;}
        if(extend<40)return;
        var facing=world.getBlockState(home).get(DrakePedestal.FACING);
        var forward=new Vec3d(facing.getOffsetX(),0,facing.getOffsetZ());
        var side=new Vec3d(-forward.z,0,forward.x);
        boolean left=(data.fittingAction&1)==0;
        double reach=data.fittingAction<4?(data.fittingAction<2?.65:-.5):data.fittingAction==6?-.65:.65;
        var work=player.getPos().add(side.multiply(left?1.7:-1.7)).add(forward.multiply(reach));
        if(farmer.squaredDistanceTo(work)>2.25||!farmer.canSee(player)){
            var at=VillagerWork.safeStation(farmer,work);
            if(at!=null)VillagerWork.walk(farmer,at,.8,true);return;
        }
        farmer.getNavigation().stop();farmer.getLookControl().lookAt(player.getX()+forward.x*reach,player.getY()+.5,player.getZ()+forward.z*reach);
        if(!data.confiscated){FarmStorage.confiscate(player,farmer);data.confiscated=true;FarmConversions.hint(player,"confiscated");}
        if(EarthenDrake.stage(player)>=0)data.fittingAction=7;
        if(data.fittingAction>=7){
            data.trainingStep=1;releaseHold();VillagerWork.clearProp(farmer);FarmConversions.hint(player,"fitting_done");dirty();return;
        }
        int index=data.fittingAction<2?0:data.fittingAction<4?1:data.fittingAction-2;
        var piece=TrainingSetKind.DRAKE.pieces().get(index);
        VillagerWork.prop(farmer,piece.item());
        if(data.fittingTicks==0)FarmConversions.hint(player,"fitting_"+data.fittingAction);
        if(++data.fittingTicks%20==0)farmer.swingHand(Hand.MAIN_HAND);
        if(data.fittingTicks>=60){
            // Hand/foot molds are native paired accessories; visibly fit each limb before committing its pair.
            boolean pairFirst=data.fittingAction==0||data.fittingAction==2;
            boolean fitted=piece.item().complete(player,piece.location())||piece.item().equipped(player).stream().anyMatch(w->w.location().equals(piece.location()));
            if(!pairFirst&&!fitted){
                var supply=TrainingSetKind.DRAKE.createStacks();for(int i=0;i<supply.size();i++)if(i!=index)supply.set(i,ItemStack.EMPTY);
                if(!TrainerLoot.equipFromMob(player,TrainingSetKind.DRAKE,supply,FarmStorage.data(farmer)::take)){data.fittingTicks=60;return;}
            }
            world.playSound(null,player.getBlockPos(),net.minecraft.sound.SoundEvents.ITEM_ARMOR_EQUIP_IRON,
                    net.minecraft.sound.SoundCategory.PLAYERS,.7f,1);
            data.fittingAction++;data.fittingTicks=0;
        }
        dirty();
    }
    private boolean worker(){
        if(farmer!=null&&(!farmer.isAlive()||farmer.isRemoved()||farmer.getWorld()!=player.getWorld())){
            VillagerWork.releaseWorker(farmer);releaseParticipant(farmer.getUuid());farmer=null;
        }
        if(farmer==null){
            var candidates=FarmConversions.residents(player.getServerWorld(),data.farm);
            candidates.sort(Comparator.comparingDouble(v->v.getUuid().equals(data.caretaker)?-1:v.squaredDistanceTo(player)));
            for(var candidate:candidates)if(reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),List.of(candidate.getUuid()))){farmer=candidate;data.caretaker=farmer.getUuid();dirty();break;}
        }
        if(farmer==null)return false;resume();farmer.addCommandTag("ssc_extras_guardian_worker");farmer.wakeUp();return true;
    }
    private void escort(){
        if(FarmConversions.detained(player,data.farm)){data.trainingStep=2;dirty();finish();return;}
        var world=player.getServerWorld();
        if(pen==null||!data.farm.waitingClear(world,pen,player,this)){
            releaseHold();pen=null;
            for(var pos:data.farm.waitingPlaces())if(data.farm.waitingClear(world,pos,player,this)
                    &&reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),List.of(GuardianPedestal.reservation(world,pos)))){pen=pos;break;}
            if(pen==null)return;
        }
        var target=FarmSite.waitingPosition(world,pen);
        if(control==null||!control.active()){
            if(farmer.squaredDistanceTo(player)>4||!farmer.canSee(player)){VillagerWork.walk(farmer,player.getPos(),.8,true);return;}
            escort=new GuardianEscort(player,target);
            control=PlayerControl.tryStart(player,CONTROL,()->new PlayerBrain(){
                public net.minecraft.world.World world(){return world;}
                public Vec3d movement(){return escort==null?Vec3d.ZERO:escort.input();}
                public boolean freeLook(){return true;}
                public void think(){if(escort!=null)escort.guide();}
                public void stop(){if(escort!=null){escort.stop();escort=null;}}
            },0);
            if(control==null){escort.stop();escort=null;return;}
        }
        var phase=recovery.sample(world.getTime(),player.getPos(),farmer.getPos(),farmer.squaredDistanceTo(player)>9,
                player.horizontalCollision||!player.isOnGround(),player.isOnGround());
        if(phase==LeashRecovery.Phase.FAILED){releaseHold();recovery.reset();pause();return;}
        VillagerWork.prop(farmer,Items.LEAD);VillagerWork.walk(farmer,phase==LeashRecovery.Phase.REGROUPING?player.getPos():target,.8,true);
    }
    private void dirty(){FarmConversionState.get(player.getServer()).markDirty();}
    private void releaseHold(){
        if(control!=null&&control.active())control.close();control=null;
        if(escort!=null)escort.stop();escort=null;
        if(stance!=null)stance.close();stance=null;
        ((FarmPresentation)player).sscExtras$fitting(0);extend=0;RitualView.end(player,this);
    }
    @Override protected void releaseParticipants(){releaseHold();if(farmer!=null&&owns(farmer.getUuid()))VillagerWork.releaseWorker(farmer);}
}
