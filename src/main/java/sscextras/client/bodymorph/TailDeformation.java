package sscextras.client.bodymorph;

import net.minecraft.client.model.*;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import sscextras.bodymorph.*;
import sscextras.client.FormTailPhysics;
import sscextras.client.PetrificationModelPose;
import sscextras.client.RiggedMesh;

/** Approved 26-pixel tail skinned across five actual body/tail joints. */
public final class TailDeformation implements BodyMorphDeformation {
    public static final String PREFIX="ssc_morph_tail_";
    // Original reference dimensions for the authoring tool. Runtime geometry uses
    // the approved doubled lengths and opened middle angle in the exported meshes.
    public static final float[] LENGTHS = {3, 3, 2.75f, 2.5f, 1.75f};
    public static final float[] WIDTHS = {3, 2.6f, 2.1f, 1.6f, 1};
    @Override public void add(ModelData data,boolean slim) {
        var parent=data.getRoot().getChild("body");
        for(int i=0;i<5;i++)parent=parent.addChild(PREFIX+i,ModelPartBuilder.create(),ModelTransform.NONE);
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
    private static float rootPitch(PlayerEntityModel<?> model,PlayerEntity player,float delta) {
        // Rest beside the sleeping body instead of threading the rigid frame
        // through its legs and mattress. The authored middle bend stays intact.
        if(player.isSleeping())return -model.body.pitch-108*MathHelper.RADIANS_PER_DEGREE;
        boolean quad=sscextras.player.PlayerStance.genericQuadruped(player);
        float recline=quad?0:player.getLeaningPitch(delta);
        float rest=(quad?20:player.isInSneakingPose()?13:0)*MathHelper.RADIANS_PER_DEGREE;
        // Lift the whole frame for low poses; preserve its 160-degree middle angle.
        return -model.body.pitch+MathHelper.lerp(recline,rest,-.10f-(float)Math.PI/2+28*MathHelper.RADIANS_PER_DEGREE);
    }
    public static ModelPart[] joints(PlayerEntityModel<?> model) {
        if(!model.body.hasChild(PREFIX+0))return new ModelPart[0];
        var result=new ModelPart[5];var parent=model.body;
        for(int i=0;i<5;i++)result[i]=parent=parent.getChild(PREFIX+i);
        return result;
    }
    @Override public void apply(PlayerEntityModel<?> model,PlayerEntity player) {
        var joints=joints(model);if(joints.length==0)return;
        float progress=renderAmount(player);var frame=StretcherMeshes.at("tail",progress);
        for(int i=0;i<5;i++) {
            var part=joints[i];part.resetTransform();part.visible=progress>0;
            part.xScale=part.yScale=part.zScale=1;
            var pivot=frame.pivot("tail_"+i).sub(frame.pivot(i==0?"body":"tail_"+(i-1))).mul(16);
            part.setPivot(pivot.x,pivot.y,pivot.z);
        }
        joints[0].pitch=rootPitch(model,player,1);
        if(player.isSleeping())joints[0].yaw=-60*MathHelper.RADIANS_PER_DEGREE;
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
        boolean resting=fixed||player.isSleeping();
        var drag=resting?FormTailPhysics.Drag.NONE:FormTailPhysics.sample(player,delta);
        float age=player.age+delta;
        for(int i=0;i<joints.length;i++) {
            joints[i].yaw=resting?0:MathHelper.clamp(drag.horizontal()*(i==0?.20f:.10f),-.14f,.14f)
                    +MathHelper.sin(age*.065f-i*.55f)*.015f*(i+1);
            if(i==0&&player.isSleeping())joints[i].yaw=-60*MathHelper.RADIANS_PER_DEGREE;
            joints[i].pitch=(i==0?rootPitch(model,player,delta):0)
                    -(resting?0:MathHelper.clamp(drag.vertical()*.045f,-.07f,.07f));
            PetrificationModelPose.joint("body_morph/tail/"+i,joints[i]);
        }
        if(progress<=0)return;
        var texture=sscextras.petrification.Petrification.replaceTexture(player)
                ?sscextras.client.PetrificationClient.texture(skinTexture):skinTexture;
        var consumer=buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(texture));
        var frame=StretcherMeshes.at("tail",progress);
        matrices.push();model.body.rotate(matrices);var entries=poseMatrices(joints,matrices);
        for(int i=0;i<5;i++)for(var part:frame.bone("tail_"+i).parts())if(part.texture()==0)
            RiggedMesh.emit(part,matrices,entries,consumer,light,1,1,1,1,
                    net.minecraft.client.render.entity.LivingEntityRenderer.getOverlay(player,0));
        matrices.pop();
    }
}
