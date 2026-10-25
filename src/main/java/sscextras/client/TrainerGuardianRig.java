package sscextras.client;

import java.util.*;
import net.minecraft.client.model.ModelPart;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector3f;
import sscextras.player.PlayerStance;
import sscextras.trainer.QuadrupedalTrainer;

/** Deforms the Guardian's existing textured limbs through the trainer joints. */
public final class TrainerGuardianRig {
    private static final float[] JOINT_FRACTIONS={0,.43f,.73f,.88f,1};
    private record Cache(float progress,float height,boolean ground,boolean mold,IdentityHashMap<RiggedMesh.Part,RiggedMesh.Part> parts) { }
    private static final Map<GuardianPlayerModel,Map<String,Cache>> CACHE=new WeakHashMap<>();
    private TrainerGuardianRig() { }
    public static void pose(GuardianPlayerModel model,PlayerEntity player,float angle,float distance,boolean statue) {
        if(!PlayerStance.quadrupedal(player)||player.isSleeping()||player.isSwimming()||player.isFallFlying()||player.hasVehicle())return;
        var body=model.body;body.pitch=MathHelper.HALF_PI;body.yaw=body.roll=0;
        body.pivotY=10;body.pivotZ=model.stage()<3?-6:0;
        if (QuadrupedalTrainer.nativeDigitigrade(player)) {
            // Pose the existing limbs without stretching or remodeling them. Solve
            // the torso angle/height from their actual sole heights.
            var shoulder=model.mesh().pivot("bipedLeftArm");
            var hip=model.mesh().pivot("bipedLeftLeg");
            float fore=model.mesh().limbBottom("bipedLeftArm")-shoulder.y;
            float hind=model.mesh().limbBottom("bipedLeftLeg")-hip.y;
            float dy=hip.y-shoulder.y,dz=hip.z-shoulder.z;
            body.pitch=(float)(Math.acos(MathHelper.clamp((fore-hind)/(float)Math.hypot(dy,dz),-1,1))-Math.atan2(dz,dy));
            var rest=model.mesh().pivot("bipedBody");
            body.pivotY=16*(1.5f-fore-MathHelper.cos(body.pitch)*(shoulder.y-rest.y)+MathHelper.sin(body.pitch)*(shoulder.z-rest.z));
        }
        float swing=(statue?0:1)*MathHelper.cos(angle*.6662f)*Math.min(.6f,distance)*.65f;
        for(String name:GuardianMesh.PLAYER_JOINTS){
            if(name.equals("bipedBody"))continue;
            var part=model.joint(name);var p=model.posedPoint("bipedBody",model.mesh().pivot(name));
            part.setPivot(p.x*16,p.y*16,p.z*16);
            if(name.endsWith("Arm")||name.endsWith("Leg")){
                part.pitch=(name.equals("bipedLeftArm")||name.equals("bipedRightLeg")?1:-1)*swing;part.yaw=part.roll=0;
            }
        }
    }
    public static boolean limb(PlayerEntity player,String owner) {
        if (QuadrupedalTrainer.nativeDigitigrade(player)) return false;
        return owner.endsWith("Arm")&&(TrainerLimbModel.active(player,true)||PlayerStance.quadrupedal(player))
                ||owner.endsWith("Leg")&&(TrainerLimbModel.active(player,false)||PlayerStance.quadrupedal(player));
    }
    public static RiggedMesh.Part deform(GuardianPlayerModel model,PlayerEntity player,String owner,RiggedMesh.Part source) {
        if(!limb(player,owner))return source;
        float progress=QuadrupedalTrainer.progress(player,owner.endsWith("Arm")?QuadrupedalTrainer.HANDS:QuadrupedalTrainer.FEET);
        boolean ground=PlayerStance.quadrupedal(player)&&!player.isSwimming()&&!player.isFallFlying()&&!player.isSleeping()&&!player.hasVehicle();
        boolean mold=!QuadrupedalTrainer.equipped(player,owner.endsWith("Arm")?QuadrupedalTrainer.HANDS:QuadrupedalTrainer.FEET,false).isEmpty();
        var poses=CACHE.computeIfAbsent(model,key->new HashMap<>());var cache=poses.get(owner);
        if(cache==null||cache.progress!=progress||cache.height!=model.joint(owner).pivotY||cache.ground!=ground||cache.mold!=mold){
            cache=new Cache(progress,model.joint(owner).pivotY,ground,mold,new IdentityHashMap<>());poses.put(owner,cache);
        }
        return cache.parts.computeIfAbsent(source,part->deformPart(model,player,owner,part));
    }
    private static RiggedMesh.Part deformPart(GuardianPlayerModel model,PlayerEntity player,String owner,RiggedMesh.Part source) {
        boolean arm=owner.endsWith("Arm");
        var rest=model.mesh().pivot(owner);
        float length=model.mesh().limbBottom(owner)-rest.y;
        float[] planes={rest.y+length*JOINT_FRACTIONS[1],rest.y+length*JOINT_FRACTIONS[2],rest.y+length*JOINT_FRACTIONS[3]};
        return RiggedMesh.deform(source,planes,point->map(model,player,owner,point));
    }
    public static Vector3f map(GuardianPlayerModel model,PlayerEntity player,String owner,Vector3f point) {
        if(!limb(player,owner))return point;
        boolean arm=owner.endsWith("Arm");float amount=QuadrupedalTrainer.progress(player,arm?QuadrupedalTrainer.HANDS:QuadrupedalTrainer.FEET);
        var rest=model.mesh().pivot(owner);float length=Math.max(.01f,model.mesh().limbBottom(owner)-rest.y);
        boolean quad=PlayerStance.quadrupedal(player)&&!player.isSwimming()&&!player.isFallFlying()&&!player.isSleeping()&&!player.hasVehicle();
        float clearance=QuadrupedalTrainer.equipped(player,arm?QuadrupedalTrainer.HANDS:QuadrupedalTrainer.FEET,false).isEmpty()?0:.45f/16;
        float target=quad?1.5f-model.joint(owner).pivotY/16-clearance:length;
        float t=(point.y-rest.y)/length;
        point.y=rest.y+(point.y-rest.y)*target/length;point.z+=bend(t,arm)*amount/16;
        if(t>.85f){float spread=(t-.85f)/.15f*amount;point.x=rest.x+(point.x-rest.x)*(1+.15f*spread);point.z-=.5f*spread/16;}
        return point;
    }
    /** Rest-frame knee, hock and ankle centers used by the surface map and mold rails. */
    public static Vector3f[] frameJoints(GuardianPlayerModel model,String owner) {
        var rest=model.mesh().pivot(owner);float length=model.mesh().limbBottom(owner)-rest.y;
        var joints=new Vector3f[3];
        for(int i=0;i<joints.length;i++)joints[i]=new Vector3f(rest.x,rest.y+length*JOINT_FRACTIONS[i+1],rest.z);
        return joints;
    }
    private static float bend(float t,boolean arm){
        float[] at=JOINT_FRACTIONS,z=arm?new float[]{0,1.3f,-.4f,-.4f,-.4f}:new float[]{0,-2.25f,1.9f,-.4f,-.4f};
        for(int i=0;i<4;i++)if(t<=at[i+1])return MathHelper.lerp(Math.max(0,(t-at[i])/(at[i+1]-at[i])),z[i],z[i+1]);
        return z[4];
    }
}
