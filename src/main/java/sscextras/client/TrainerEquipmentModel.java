package sscextras.client;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

/** Shared posed mold geometry for worn equipment and the empty animated set. */
public final class TrainerEquipmentModel {
    private final TrainerMoldModel mold = new TrainerMoldModel();
    public void limb(MatrixStack m, VertexConsumerProvider b, int light, ModelPart root, boolean arm, boolean left, boolean changed, boolean ground, boolean quad) {
        limb(m,b,light,root,arm,left,changed,ground,quad,false);
    }
    public void limb(MatrixStack m, VertexConsumerProvider b, int light, ModelPart root, boolean arm, boolean left, boolean changed, boolean ground, boolean quad, boolean claws) {
        limb(m,b,light,root,arm,left,changed,ground,quad,claws,0,1);
    }
    /** Temporary fitting pose: thread along the limb axis through its expanded cuffs, then close in place. */
    public void limb(MatrixStack m, VertexConsumerProvider b, int light, ModelPart root, boolean arm, boolean left, boolean changed, boolean ground, boolean quad, boolean claws, float slide, float opening) {
        m.push(); root.rotate(m);
        m.translate(0,slide/16,0);m.scale(opening,1,opening);
        if (changed) {
            float sideReach=2.62f;
            for(String name:new String[]{"upper","lower","pastern"})
                sideReach=Math.max(sideReach,2.62f*TrainerLimbModel.joint(root,name).xScale);
            for (String name : new String[]{"upper","lower"}) {
                var joint=TrainerLimbModel.joint(root,name);
                float along=name.equals("upper")?2:2.6f;
                m.push(); joint.rotate(m);m.translate(0,along/16,0);
                // Keep a cuff's physical height fixed as its supporting bone
                // changes length; clear the skin's outer clothing layer too.
                mold.fittedBand(m,b,light,4.7f,4.7f,joint.yScale);
                m.pop();
                for(int side:new int[]{-1,1}){
                    var atCuff=TrainerLimbModel.localPoint(joint,side*2.49f,along,0);
                    var atRail=new org.joml.Vector3f(joint.pivotX+side*sideReach,atCuff.y,atCuff.z);
                    mold.rod(m,b,light,atCuff,atRail);
                }
            }
            // One hinged rail down each side follows the actual joint centers.
            // Front/back corner routes crossed at tight knees and hocks; the
            // lateral route clears every joint without changing the anatomy.
            for(int side:new int[]{-1,1}){
                var upper=TrainerLimbModel.joint(root,"upper");
                var previous=TrainerLimbModel.localPoint(upper,0,2,0);previous.x+=side*sideReach;
                for(String name:new String[]{"lower","pastern","paw"}){
                    var joint=TrainerLimbModel.joint(root,name);
                    var next=new org.joml.Vector3f(joint.pivotX+side*sideReach,joint.pivotY,joint.pivotZ);
                    mold.rod(m,b,light,previous,next);previous=next;
                }
                var rim=TrainerLimbModel.localPoint(TrainerLimbModel.joint(root,"paw"),side*2.42f,0,0);
                mold.rod(m,b,light,previous,rim);
            }
            m.push(); TrainerLimbModel.joint(root,"paw").rotate(m); mold.foot(m,b,light,claws); m.pop();
        } else {
            float x=arm ? (left?1:-1) : 0;
            float upper=arm?1.5f:3.5f, lower=arm?6.3f:7.7f;
            float sole=TrainerLimbModel.moldAnkle(arm,quad);
            for (float height : new float[]{upper,lower}) {
                m.push(); m.translate(x/16,height/16,0); mold.fittedBand(m,b,light,4.7f,4.7f,1); m.pop();
                for(int side:new int[]{-1,1})
                    mold.rod(m,b,light,new org.joml.Vector3f(x+side*2.49f,height,0),
                            new org.joml.Vector3f(x+side*2.62f,height,0));
            }
            // The same two side rails begin straight on the untouched native
            // limbs, then follow the articulated joints as anatomy develops.
            for(int side:new int[]{-1,1}) {
                var ankle=new org.joml.Vector3f(x+side*2.62f,sole,0);
                mold.rod(m,b,light,new org.joml.Vector3f(x+side*2.62f,upper,0),ankle);
                mold.rod(m,b,light,ankle,new org.joml.Vector3f(x+side*2.42f,sole,0));
            }
            m.translate(x/16,sole/16,0);
            if(ground)m.multiply(RotationAxis.POSITIVE_X.rotation(TrainerLimbModel.supportPitch(root)));
            mold.foot(m,b,light,claws);
        }
        m.pop();
    }
}
