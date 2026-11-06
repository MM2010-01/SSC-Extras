package sscextras.client;

import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.client.model.ModelPart;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector3f;

/** Pose the actual shared humanoid rig on the slab; morph deformations and equipment run afterward. */
public final class FarmFittingPose {
    private static final java.util.Map<PlayerEntityModel<?>,float[]> SCALES=new java.util.WeakHashMap<>();
    private FarmFittingPose(){}
    /** Restore before vanilla/other morphs pose this shared model for its next wearer. */
    public static void reset(PlayerEntityModel<?> model){
        var scales=SCALES.remove(model);if(scales==null)return;
        var limbs=limbs(model);for(int i=0;i<limbs.length;i++)limbs[i].yScale=scales[i];
    }
    private static ModelPart[] limbs(PlayerEntityModel<?> m){return new ModelPart[]{m.leftArm,m.rightArm,m.leftLeg,m.rightLeg,m.leftSleeve,m.rightSleeve,m.leftPants,m.rightPants};}
    public static void apply(PlayerEntityModel<?> model,PlayerEntity player){
        if(sscextras.farm.FarmPresentation.fitting(player)==0||model instanceof AuthoredPlayerModel
                ||!sscextras.player.PlayerStance.genericQuadruped(player))return;
        model.body.setPivot(0,12,-5.5f);model.body.pitch=1.45f;model.body.yaw=model.body.roll=0;
        model.head.setPivot(0,12,-5.5f);model.head.pitch=model.head.yaw=model.head.roll=0;
        model.leftArm.setPivot(5,14,-5.5f);model.rightArm.setPivot(-5,14,-5.5f);
        var hip=TrainerLimbModel.localPoint(model.body,0,12,0);
        model.leftLeg.setPivot(2,hip.y,hip.z);model.rightLeg.setPivot(-2,hip.y,hip.z);
        for(var limb:new ModelPart[]{model.leftArm,model.rightArm,model.leftLeg,model.rightLeg}){
            boolean arm=limb==model.leftArm||limb==model.rightArm;boolean left=limb==model.leftArm||limb==model.leftLeg;
            limb.pitch=arm?-.13f:.4f;limb.yaw=0;limb.roll=(left?-1:1)*(arm?.17f:.43f);
        }
        model.leftSleeve.copyTransform(model.leftArm);model.rightSleeve.copyTransform(model.rightArm);
        model.leftPants.copyTransform(model.leftLeg);model.rightPants.copyTransform(model.rightLeg);
        model.hat.copyTransform(model.head);model.jacket.copyTransform(model.body);
    }
    /** SSC's common all-fours clip translates the whole renderer before local model transforms. */
    public static void align(PlayerEntityModel<?> model,PlayerEntity player){
        if(sscextras.farm.FarmPresentation.fitting(player)==0||model instanceof AuthoredPlayerModel
                ||!sscextras.player.PlayerStance.genericQuadruped(player))return;
        float contact=0;
        for(int i=0;i<4;i++){
            boolean arm=i<2;var limb=arm?i==0?model.leftArm:model.rightArm:i==2?model.leftLeg:model.rightLeg;
            contact+=contact(player,limb,arm,i%2==0)/4;
        }
        float floor=TrainerLimbModel.floorHeight(player)-.14f;
        float y=floor-contact,z=0,x=0;
        if(player instanceof dev.kosmx.playerAnim.impl.IAnimatedPlayer animated&&animated.playerAnimator_getAnimation().isActive()){
            var global=animated.playerAnimator_getAnimation().get3DTransform("body",dev.kosmx.playerAnim.api.TransformType.POSITION,dev.kosmx.playerAnim.core.util.Vec3f.ZERO);
            x=global.getX()*16/.9375f;z=-global.getZ()*16/.9375f;
        }
        for(var part:new ModelPart[]{model.body,model.jacket,model.head,model.hat,model.leftArm,model.rightArm,
                model.leftLeg,model.rightLeg,model.leftSleeve,model.rightSleeve,model.leftPants,model.rightPants}){
            part.pivotY+=y;part.pivotX+=x;part.pivotZ+=z;
        }
        var limbs=limbs(model);var scales=new float[limbs.length];
        for(int i=0;i<limbs.length;i++)scales[i]=limbs[i].yScale;
        SCALES.put(model,scales);
        // Each mechanical hold fits its own reach while its shoulder/hip stays attached.
        // This is a local pose transform, restored before the next model use; no mesh is rebuilt.
        for(int i=0;i<4;i++){
            var limb=limbs[i];boolean arm=i<2,left=i%2==0;
            for(int pass=0;pass<2;pass++){
                float before=contact(player,limb,arm,left),scale=limb.yScale;
                limb.yScale=scale+.01f;
                float slope=(contact(player,limb,arm,left)-before)/.01f;
                limb.yScale=scale+(floor-before)/slope;
            }
            limbs[i+4].copyTransform(limb);
        }
    }
    public static float contact(PlayerEntity player,ModelPart root,boolean arm,boolean left){
        boolean worn=!sscextras.trainer.QuadrupedalTrainer.equipped(player,
                arm?sscextras.trainer.QuadrupedalTrainer.HANDS:sscextras.trainer.QuadrupedalTrainer.FEET,false).isEmpty();
        int action=((sscextras.farm.FarmPresentation)player).sscExtras$fitting()>>>8;
        worn|=left&&action==(arm?1:3);
        if(!TrainerLimbModel.active(player,arm)&&worn){
            float lowest=Float.NEGATIVE_INFINITY;
            for(float x:new float[]{-1.4f,1.4f})for(float z:new float[]{-3.9f,1.4f}){
                var sole=new Vector3f(x,2.5f,z).rotateX(TrainerLimbModel.supportPitch(root));
                lowest=Math.max(lowest,TrainerLimbModel.localPoint(root,sole.x+(arm?(left?1:-1):0),
                        sole.y+TrainerLimbModel.moldAnkle(arm,true),sole.z).y);
            }
            return lowest;
        }
        return TrainerLimbModel.supportHeight(player,root,arm);
    }

}
