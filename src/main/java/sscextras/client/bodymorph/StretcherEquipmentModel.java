package sscextras.client.bodymorph;

import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sscextras.client.RiggedMesh;

/** Approved padded frames share saved growth anchors and native joints with their anatomy. */
public final class StretcherEquipmentModel {
    private static void draw(StretcherMeshes.Frame frame,String bone,MatrixStack m,VertexConsumer vertices,int light) {
        frame.emit(bone,1,m,null,vertices,light,1,1,1,1,OverlayTexture.DEFAULT_UV);
    }
    public void snout(PlayerEntityModel<?> model,PlayerEntity player,MatrixStack m,VertexConsumerProvider b,int light) {
        snout(model.head,SnoutDeformation.renderAmount(player),m,b,light);
    }
    public void snout(net.minecraft.client.model.ModelPart head,float amount,MatrixStack m,VertexConsumerProvider b,int light) {
        var frame=StretcherMeshes.at("snout",amount);
        m.push();head.rotate(m);
        draw(frame,"gear",m,b.getBuffer(RenderLayer.getEntityCutoutNoCull(StretcherMeshes.MATERIAL)),light);m.pop();
    }
    public void spine(PlayerEntityModel<?> model,PlayerEntity player,MatrixStack m,VertexConsumerProvider b,int light) {
        tail(model.body,TailDeformation.joints(model),TailDeformation.renderAmount(player),m,b,light);
    }
    public void tail(net.minecraft.client.model.ModelPart body,net.minecraft.client.model.ModelPart[] joints,
            float amount,MatrixStack m,VertexConsumerProvider b,int light) {
        var frame=StretcherMeshes.at("tail",amount);
        if(joints.length==0)return;
        var vertices=b.getBuffer(RenderLayer.getEntityCutoutNoCull(StretcherMeshes.MATERIAL));
        m.push();body.rotate(m);draw(frame,"body",m,vertices,light);
        // Bridge the actual waist and cuff endpoints. Only the axial length of
        // the saved telescoping rods changes; cross-sections and UVs stay intact.
        var pose=new MatrixStack();joints[0].rotate(pose);
        for(String side:new String[]{"left","right"}) {
            var start=frame.pivot("rod_"+side);
            var end=frame.pivot("rod_end_"+side).sub(frame.pivot("tail_0"));
            pose.peek().getPositionMatrix().transformPosition(end);
            var direction=new Vector3f(end).sub(start);float length=direction.length();
            if(length<1e-6f)continue;
            m.push();m.translate(start.x,start.y,start.z);
            m.multiply(new Quaternionf().rotationTo(new Vector3f(0,1,0),direction.div(length)));
            m.scale(1,length,1);draw(frame,"rod_"+side,m,vertices,light);m.pop();
        }
        var entries=TailDeformation.poseMatrices(joints,m);
        for(int i=0;i<joints.length;i++) {
            m.push();joints[i].rotate(m);
            frame.emit("tail_"+i,1,m,entries,vertices,light,1,1,1,1,OverlayTexture.DEFAULT_UV);
        }
        for(int i=0;i<joints.length;i++)m.pop();m.pop();
    }
}
