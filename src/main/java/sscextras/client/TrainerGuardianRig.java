package sscextras.client;

import java.util.*;
import net.minecraft.client.model.ModelPart;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector3f;
import sscextras.entities.player.PlayerStance;
import sscextras.items.trainer.QuadrupedalTrainer;

/** Deforms the Guardian's existing textured limbs through the trainer joints. */
public final class TrainerGuardianRig {
    private static final float[] JOINT_FRACTIONS={0,.43f,.73f,.88f,1};
    private static final float[] ARM_BEND={0,1.3f,-.4f,-.4f,-.4f},LEG_BEND={0,-2.25f,1.9f,-.4f,-.4f};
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
    /** Model-load joint cuts, shared by all wearers and poses of this resource. */
    public static RiggedMesh.Part prepare(GuardianMesh mesh,String owner,RiggedMesh.Part source) {
        var rest=mesh.pivot(owner);float length=mesh.limbBottom(owner)-rest.y;
        return RiggedMesh.prepareDeformation(source,new float[]{rest.y+length*JOINT_FRACTIONS[1],
                rest.y+length*JOINT_FRACTIONS[2],rest.y+length*JOINT_FRACTIONS[3]});
    }
    /** Read wearer settings once per limb draw, never once per vertex. Null means the saved surface. */
    public static java.util.function.UnaryOperator<Vector3f> mapping(GuardianPlayerModel model,PlayerEntity player,String owner) {
        if(!limb(player,owner))return null;
        boolean arm=owner.endsWith("Arm");float amount=QuadrupedalTrainer.progress(player,arm?QuadrupedalTrainer.HANDS:QuadrupedalTrainer.FEET);
        var rest=model.mesh().pivot(owner);float length=Math.max(.01f,model.mesh().limbBottom(owner)-rest.y);
        boolean quad=PlayerStance.quadrupedal(player)&&!player.isSwimming()&&!player.isFallFlying()&&!player.isSleeping()&&!player.hasVehicle();
        float clearance=QuadrupedalTrainer.equipped(player,arm?QuadrupedalTrainer.HANDS:QuadrupedalTrainer.FEET,false).isEmpty()?0:.45f/16;
        float target=quad?1.5f-model.joint(owner).pivotY/16-clearance:length;
        return point->{
            float t=(point.y-rest.y)/length;
            point.y=rest.y+(point.y-rest.y)*target/length;point.z+=bend(t,arm)*amount/16;
            if(t>.85f){float spread=(t-.85f)/.15f*amount;point.x=rest.x+(point.x-rest.x)*(1+.15f*spread);point.z-=.5f*spread/16;}
            return point;
        };
    }
    public static Vector3f map(GuardianPlayerModel model,PlayerEntity player,String owner,Vector3f point) {
        var map=mapping(model,player,owner);return map==null?point:map.apply(point);
    }
    /** Rest-frame knee, hock and ankle centers used by the surface map and mold rails. */
    public static Vector3f[] frameJoints(GuardianPlayerModel model,String owner) {
        var rest=model.mesh().pivot(owner);float length=model.mesh().limbBottom(owner)-rest.y;
        var joints=new Vector3f[3];
        for(int i=0;i<joints.length;i++)joints[i]=new Vector3f(rest.x,rest.y+length*JOINT_FRACTIONS[i+1],rest.z);
        return joints;
    }
    private static float bend(float t,boolean arm){
        float[] at=JOINT_FRACTIONS,z=arm?ARM_BEND:LEG_BEND;
        for(int i=0;i<4;i++)if(t<=at[i+1])return MathHelper.lerp(Math.max(0,(t-at[i])/(at[i+1]-at[i])),z[i],z[i+1]);
        return z[4];
    }
}
