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
        if(sscextras.events.farm.FarmPresentation.fitting(player)==0||model instanceof AuthoredPlayerModel
                ||!sscextras.entities.player.PlayerStance.genericQuadruped(player))return;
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
        if(sscextras.events.farm.FarmPresentation.fitting(player)==0||model instanceof AuthoredPlayerModel
                ||!sscextras.entities.player.PlayerStance.genericQuadruped(player))return;
        float contact=0;
        var seats=new float[4];
        for(int i=0;i<4;i++){
            boolean arm=i<2;var limb=arm?i==0?model.leftArm:model.rightArm:i==2?model.leftLeg:model.rightLeg;
            seats[i]=moldSeat(player,arm,i%2==0,equipped(player,arm));
            contact+=contact(player,limb,arm,i%2==0,seats[i])/4;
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
                float before=contact(player,limb,arm,left,seats[i]),scale=limb.yScale;
                limb.yScale=scale+.01f;
                float slope=(contact(player,limb,arm,left,seats[i])-before)/.01f;
                limb.yScale=scale+(floor-before)/slope;
            }
            limbs[i+4].copyTransform(limb);
        }
        // Present the paw to the sleeve before it threads over the distal end.
        // The three planted limbs and shoulder/hip pivots keep supporting the body.
        int action=sscextras.events.farm.FarmPresentation.action(player);
        if(sscextras.events.farm.FarmPresentation.cursed(player)&&action<4
                &&!sscextras.blocks.pedestal.PedestalFitting.present(player,action)){
            float ticks=sscextras.events.farm.FarmPresentation.actionTicks(player,
                    net.minecraft.client.MinecraftClient.getInstance().getTickDelta());
            var limb=limbs[action];
            limb.pitch+=(action<2?-1.35f:1.02f)*fittingLift(ticks);
            limbs[action+4].copyTransform(limb);
        }
    }
    public static float fittingLift(float ticks){return smooth(ticks/10)*(1-smooth((ticks-48)/12));}
    public static float fittingSlide(float ticks){return smooth((ticks-10)/35);}
    static float fittingClosure(float slide){return smooth((slide-.65f)/.35f);}
    private static float smooth(float value){value=MathHelper.clamp(value,0,1);return value*value*(3-2*value);}
    /** A stationary slab point in the player model frame, compensating SSC's whole-body clip offset. */
    public static Vector3f pedestalPoint(PlayerEntity player,float x,float height,float z){
        float delta=net.minecraft.client.MinecraftClient.getInstance().getTickDelta();
        float widthScale=virtuoel.pehkui.util.ScaleUtils.getModelWidthScale(player,delta);
        float heightScale=virtuoel.pehkui.util.ScaleUtils.getModelHeightScale(player,delta);
        var point=new Vector3f(x/widthScale,TrainerLimbModel.floorHeight(player)-height/heightScale,z/widthScale);
        if(player instanceof dev.kosmx.playerAnim.impl.IAnimatedPlayer animated&&animated.playerAnimator_getAnimation().isActive()){
            var global=animated.playerAnimator_getAnimation().get3DTransform("body",dev.kosmx.playerAnim.api.TransformType.POSITION,dev.kosmx.playerAnim.core.util.Vec3f.ZERO);
            point.add(global.getX()*16/.9375f,0,-global.getZ()*16/.9375f);
        }
        return point;
    }
    private static boolean equipped(PlayerEntity player, boolean arm) {
        return !sscextras.items.trainer.QuadrupedalTrainer.equipped(player,
                arm?sscextras.items.trainer.QuadrupedalTrainer.HANDS:sscextras.items.trainer.QuadrupedalTrainer.FEET,false).isEmpty();
    }
    private static float moldSeat(PlayerEntity player, boolean arm, boolean left, boolean worn) {
        if (worn) return 1;
        int limb=(arm?0:2)+(left?0:1);
        int action=sscextras.events.farm.FarmPresentation.action(player);
        if (left && action==limb+1 && !sscextras.blocks.pedestal.PedestalFitting.present(player,limb))
            return 1;
        if (action==limb && sscextras.events.farm.FarmPresentation.cursed(player)
                && !sscextras.blocks.pedestal.PedestalFitting.present(player,limb)) {
            float ticks=sscextras.events.farm.FarmPresentation.actionTicks(player,net.minecraft.client.MinecraftClient.getInstance().getTickDelta());
            return fittingClosure(fittingSlide(ticks));
        }
        return 0;
    }
    public static float contact(PlayerEntity player,ModelPart root,boolean arm,boolean left){
        return contact(player,root,arm,left,moldSeat(player,arm,left,equipped(player,arm)));
    }
    private static float contact(PlayerEntity player,ModelPart root,boolean arm,boolean left,float seat){
        if (seat == 1) return TrainerLimbModel.supportHeight(player,root,arm,left,true);
        float bare = TrainerLimbModel.supportHeight(player,root,arm,left,false);
        return seat == 0 ? bare : MathHelper.lerp(seat,bare,TrainerLimbModel.supportHeight(player,root,arm,left,true));
    }

}
