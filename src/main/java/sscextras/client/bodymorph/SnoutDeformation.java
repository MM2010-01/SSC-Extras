package sscextras.client.bodymorph;

import net.minecraft.client.model.*;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import sscextras.bodymorph.*;
import sscextras.client.PetrificationModelPose;
import sscextras.client.RiggedMesh;

/** Approved saved surfaces replace native head cuboids on that same head/jaw rig. */
public final class SnoutDeformation implements BodyMorphDeformation {
    public static final String PREFIX="ssc_morph_snout_";
    @Override public void add(ModelData data,boolean slim) {
        for(String name:new String[]{"head","hat"})data.getRoot().getChild(name).addChild(
                PREFIX+"jaw",ModelPartBuilder.create(),ModelTransform.pivot(0,-1,-4));
    }
    public static float amount(PlayerEntity player) {
        return Stretchers.originalBody(player)?BodyMorphs.progress(player,BodyParts.FACE,Stretchers.SNOUT_SHAPE):0;
    }
    public static float renderAmount(PlayerEntity player) {
        return PetrificationModelPose.parameter("snout/growth",amount(player));
    }
    public static float front(PlayerEntity player) { return StretcherMeshes.at("snout",renderAmount(player)).pivot("mouth").z*16; }
    public static boolean fitted(PlayerEntity player) {
        return Stretchers.SNOUT.equipped(player).stream().anyMatch(worn->Stretchers.SNOUT.visible(player,worn));
    }
    @Override public void apply(PlayerEntityModel<?> model,PlayerEntity player) {
        if(!model.head.hasChild(PREFIX+"jaw"))return;
        float progress=renderAmount(player);var frame=StretcherMeshes.at("snout",progress);
        boolean fixed=fitted(player);
        for(var root:new ModelPart[]{model.head,model.hat}) {
            if(progress>0)BodyMorphModels.claim(root);
            var jaw=root.getChild(PREFIX+"jaw");jaw.resetTransform();jaw.visible=progress>0;
            jaw.xScale=jaw.yScale=jaw.zScale=1;
            var pivot=frame.pivot("jaw").mul(16);jaw.setPivot(pivot.x,pivot.y,pivot.z);
            // The approved mouth ring is rigid. Eating remains available; the
            // original jaw animation resumes when the device is released.
            jaw.pitch=!fixed&&player.isUsingItem()&&player.getActiveItem().isFood()
                    ?progress*(.07f+.05f*MathHelper.sin(player.getItemUseTime()*.8f)):0;
            PetrificationModelPose.joint("body_morph/snout_v2/"+(root==model.hat?"hat/":"skin/")+"jaw",jaw);
        }
    }
    @Override public void renderSurface(PlayerEntityModel<?> model,AbstractClientPlayerEntity player,MatrixStack matrices,
                                        VertexConsumer vertices,int light,int overlay,float red,float green,float blue,float alpha) {
        float progress=renderAmount(player);if(progress<=0||!model.head.hasChild(PREFIX+"jaw"))return;
        var frame=StretcherMeshes.at("snout",progress);
        for(int layer=0;layer<2;layer++) {
            var root=layer==0?model.head:model.hat;if(!root.visible)continue;
            matrices.push();root.rotate(matrices);
            for(var part:frame.bone(layer==0?"head":"hat").parts())
                RiggedMesh.emit(part,matrices,null,vertices,light,red,green,blue,alpha,overlay);
            var jaw=root.getChild(PREFIX+"jaw");
            if(jaw.visible) {
                matrices.push();jaw.rotate(matrices);
                for(var part:frame.bone(layer==0?"jaw":"hat_jaw").parts())
                    RiggedMesh.emit(part,matrices,null,vertices,light,red,green,blue,alpha,overlay);
                matrices.pop();
            }
            matrices.pop();
        }
    }
}
