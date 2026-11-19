package sscextras.client;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Vector3f;

/** Four retained telescoping arms join the slab to the real posed limb frames. */
public final class FarmFittingRenderer extends FeatureRenderer<AbstractClientPlayerEntity,PlayerEntityModel<AbstractClientPlayerEntity>> {
    private final TrainerMoldModel hardware=new TrainerMoldModel();
    private final TrainerEquipmentModel fittingMold=new TrainerEquipmentModel();
    private final CursedPedestalRenderer cursed=new CursedPedestalRenderer();
    public FarmFittingRenderer(PlayerEntityRenderer renderer){super(renderer);}
    @Override public void render(MatrixStack matrices,VertexConsumerProvider buffers,int light,AbstractClientPlayerEntity player,
            float limbAngle,float limbDistance,float delta,float age,float headYaw,float headPitch){
        int ticks=sscextras.events.farm.FarmPresentation.fitting(player);if(ticks==0||player.isSpectator())return;
        float extension=Math.min(1,sscextras.events.farm.FarmPresentation.fitting(player,delta)/40f);extension=extension*extension*(3-2*extension);
        var model=getContextModel();
        int action=sscextras.events.farm.FarmPresentation.action(player);
        for(int i=0;i<4;i++){
            boolean arm=i<2,left=i%2==0;
            var root=arm?left?model.leftArm:model.rightArm:left?model.leftLeg:model.rightLeg;
            boolean changed=TrainerLimbModel.active(player,arm)&&root.hasChild("ssc_trainer_lower");
            // Paired accessory slots commit together; keep the first fitted limb visible in the meantime.
            if(left&&action==(arm?1:3)&&sscextras.items.trainer.QuadrupedalTrainer.equipped(player,
                    arm?sscextras.items.trainer.QuadrupedalTrainer.HANDS:sscextras.items.trainer.QuadrupedalTrainer.FEET,false).isEmpty())
                fittingMold.limb(matrices,buffers,light,root,arm,true,changed,true,true);
            var joint=changed?TrainerLimbModel.joint(root,"lower"):null;
            var point=joint==null?new Vector3f(arm?(left?1:-1):0,4.7f,0):TrainerLimbModel.localPoint(joint,0,1.2f,0);
            var cuff=TrainerLimbModel.localPoint(root,point.x,point.y,point.z);
            var anchor=FarmFittingPose.pedestalPoint(player,left?14:-14,-.5f,arm?-7:8);
            var elbow=new Vector3f(anchor.x+(left?-2:2),anchor.y+(cuff.y-anchor.y)*extension,anchor.z);
            var end=new Vector3f(anchor).lerp(cuff,extension);
            hardware.rod(matrices,buffers,light,anchor,elbow,2.2f,.7f);
            hardware.rod(matrices,buffers,light,elbow,end,1.6f,.85f);
            matrices.push();
            // The final clamp uses the exact same limb rotation as the mold, skin and armor.
            if(extension>=.999f){root.rotate(matrices);if(joint!=null){joint.rotate(matrices);matrices.translate(0,1.2/16,0);}else matrices.translate(point.x/16,point.y/16,point.z/16);}
            else matrices.translate(end.x/16,end.y/16,end.z/16);
            hardware.fittedBand(matrices,buffers,light,5,5,joint==null?1:joint.yScale);matrices.pop();
        }
        cursed.render(model,player,matrices,buffers,light,delta);
    }
    static Vector3f cuffPoint(PlayerEntityModel<?> model,net.minecraft.entity.player.PlayerEntity player,int limb) {
        boolean arm=limb<2,left=limb%2==0;
        var root=arm?left?model.leftArm:model.rightArm:left?model.leftLeg:model.rightLeg;
        var joint=TrainerLimbModel.active(player,arm)&&root.hasChild("ssc_trainer_lower")?TrainerLimbModel.joint(root,"lower"):null;
        var point=joint==null?new Vector3f(arm?(left?1:-1):0,4.7f,0):TrainerLimbModel.localPoint(joint,0,1.2f,0);
        return TrainerLimbModel.localPoint(root,point.x,point.y,point.z);
    }
}
