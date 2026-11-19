package sscextras.client.bodymorph;

import net.minecraft.client.model.*;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import sscextras.entities.player.bodymorph.*;
import sscextras.client.FormTailPhysics;
import sscextras.client.PetrificationModelPose;
import sscextras.client.RiggedMesh;
import sscextras.items.morph.Stretchers;

/** Thick 26-pixel tail skinned across five actual body/tail joints. */
public final class TailDeformation implements BodyMorphDeformation {
    public static final String PREFIX="ssc_morph_tail_";
    public static final int JOINTS=5;
    // Original reference dimensions for the authoring tool. Runtime geometry uses
    // the approved doubled lengths and opened middle angle in the exported meshes.
    public static final float[] LENGTHS = {3, 3, 2.75f, 2.5f, 1.75f};
    public static final float[] WIDTHS = {3, 2.6f, 2.1f, 1.6f, 1};
    @Override public void add(ModelData data,boolean slim) {
        var parent=data.getRoot().getChild("body");
        for(int i=0;i<JOINTS;i++)parent=parent.addChild(PREFIX+i,ModelPartBuilder.create(),ModelTransform.NONE);
    }
    public static float amount(PlayerEntity player) {
        return Stretchers.originalBody(player)?BodyMorphs.progress(player,BodyParts.TAIL,Stretchers.TAIL_SHAPE):0;
    }
    public static float renderAmount(PlayerEntity player) {
        return PetrificationModelPose.parameter("tail/growth",amount(player));
    }
    public static boolean fitted(PlayerEntity player) {
        return Stretchers.SPINE.equipped(player).stream().anyMatch(worn->Stretchers.SPINE.visible(player,worn));
    }
    private static float sleepFold(PlayerEntity player) {
        // Even a short new tail must fold clear of the mattress; deploy by 5%.
        return MathHelper.clamp(renderAmount(player)*20,0,1);
    }
    private static float rootPitch(PlayerEntityModel<?> model,PlayerEntity player,float delta) {
        float extend=MathHelper.clamp(renderAmount(player)*4,0,1);
        // Rest beside the sleeping body instead of threading the rigid frame
        // through its legs and mattress. The authored middle bend stays intact.
        if(player.isSleeping())return sleepFold(player)*(-model.body.pitch-108*MathHelper.RADIANS_PER_DEGREE);
        boolean quad=sscextras.entities.player.PlayerStance.genericQuadruped(player);
        float recline=quad?0:player.getLeaningPitch(delta);
        float rest=(quad?20:player.isInSneakingPose()?13:0)*MathHelper.RADIANS_PER_DEGREE;
        // Align the first section with the torso's long axis during swimming.
        return extend*MathHelper.lerp(recline,rest,-(float)Math.PI/2+28*MathHelper.RADIANS_PER_DEGREE);
    }
    public static ModelPart[] joints(PlayerEntityModel<?> model) {
        if(!model.body.hasChild(PREFIX+0))return new ModelPart[0];
        var result=new ModelPart[JOINTS];var parent=model.body;
        for(int i=0;i<JOINTS;i++)result[i]=parent=parent.getChild(PREFIX+i);
        return result;
    }
    @Override public void apply(PlayerEntityModel<?> model,PlayerEntity player) {
        var joints=joints(model);if(joints.length==0)return;
        float progress=renderAmount(player);
        float horizontal=sscextras.entities.player.PlayerStance.genericQuadruped(player)?1:player.getLeaningPitch(1);
        poseJoints(model,progress,player.isSleeping()?0:horizontal);
        joints[0].pitch=rootPitch(model,player,1);
        if(player.isSleeping())joints[0].yaw=-60*MathHelper.RADIANS_PER_DEGREE*sleepFold(player);
        if(!player.isSleeping())FormTailPhysics.counterTilt(joints[0],model.body.pitch*MathHelper.clamp(progress*4,0,1));
    }
    /** Bind the saved tail to a real body rig; callers supply posture and animation independently. */
    public static void poseJoints(PlayerEntityModel<?> model,float progress,float horizontal) {
        var joints=joints(model);if(joints.length==0)return;
        var frame=StretcherMeshes.at("tail",progress);
        for(int i=0;i<JOINTS;i++) {
            var part=joints[i];part.resetTransform();part.visible=progress>0;
            part.xScale=part.yScale=part.zScale=1;
            var pivot=frame.pivot("tail_"+i).sub(frame.pivot(i==0?"body":"tail_"+(i-1))).mul(16);
            part.setPivot(pivot.x,pivot.y,pivot.z);
        }
        if(horizontal>0) {
            // Join the rear of the posed pelvis, rather than its upper surface.
            float extend=MathHelper.clamp(progress*4,0,1)*horizontal;
            joints[0].pivotY=MathHelper.lerp(extend,joints[0].pivotY,11.75f);
            joints[0].pivotZ=MathHelper.lerp(extend,joints[0].pivotZ,.45f);
        }
    }
    /** Both surfaces at each shared boundary use this same actual native joint. */
    public static MatrixStack.Entry[] poseMatrices(ModelPart[] joints,MatrixStack matrices) {
        var result=new MatrixStack.Entry[joints.length];
        for(int i=0;i<joints.length;i++){matrices.push();joints[i].rotate(matrices);result[i]=matrices.peek();}
        for(int i=0;i<joints.length;i++)matrices.pop();
        return result;
    }
    @Override public void render(PlayerEntityModel<?> model,AbstractClientPlayerEntity player,MatrixStack matrices,
                                 VertexConsumerProvider buffers,int light,float delta,net.minecraft.util.Identifier skinTexture) {
        if(!model.body.visible)return;
        float progress=renderAmount(player);boolean fixed=fitted(player);
        if(progress<=0&&!fixed)return;
        var joints=joints(model);if(joints.length==0)return;
        boolean resting=player.isSleeping()||sscextras.entities.petrification.Petrification.poseLocked(player);
        if(resting)FormTailPhysics.reset(player);
        var drag=resting||progress<=0?FormTailPhysics.Drag.NONE:FormTailPhysics.sample(player,delta);
        float age=player.age+delta,extend=MathHelper.clamp(progress*4,0,1);
        float walk=MathHelper.clamp(player.limbAnimator.getSpeed(delta),0,1),stride=player.limbAnimator.getPos(delta);
        for(int i=0;i<joints.length;i++) {
            float along=i/(float)(JOINTS-1);
            boolean locked=resting;
            joints[i].roll=0;
            joints[i].yaw=locked?0:extend*(MathHelper.clamp(drag.horizontal()*(i==0?.5f:.35f+.20f*along),-.35f,.35f)
                    +MathHelper.sin(age/6-i*.7854f)*.05f*(1-walk)
                    +MathHelper.cos(stride*.6662f-i*.7854f)*walk*(i==0?.12f:.06f));
            if(i==0&&player.isSleeping())joints[i].yaw=-60*MathHelper.RADIANS_PER_DEGREE*sleepFold(player);
            joints[i].pitch=(i==0?rootPitch(model,player,delta):0)
                    -(locked?0:extend*MathHelper.clamp(drag.vertical()*(.20f+.12f*along),-.18f,.18f));
            if(i==0&&!player.isSleeping())FormTailPhysics.counterTilt(joints[i],model.body.pitch*extend);
            // Do not reinterpret transforms saved for the previous ten-joint rig.
            PetrificationModelPose.joint("body_morph/tail_v4/"+i,joints[i]);
        }
        if(progress<=0)return;
        var texture=sscextras.entities.petrification.Petrification.replaceTexture(player)
                ?sscextras.client.PetrificationClient.texture(skinTexture):skinTexture;
        var consumer=buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(texture));
        var frame=StretcherMeshes.at("tail",progress);
        matrices.push();model.body.rotate(matrices);var entries=poseMatrices(joints,matrices);
        for(int i=0;i<JOINTS;i++)frame.emit("tail_"+i,0,matrices,entries,consumer,light,1,1,1,1,
                    net.minecraft.client.render.entity.LivingEntityRenderer.getOverlay(player,0));
        matrices.pop();
    }
}
