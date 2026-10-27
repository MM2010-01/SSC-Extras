package sscextras.client.bodymorph;

import java.util.*;
import mod.azure.azurelib.cache.object.*;
import mod.azure.azurelib.renderer.layer.GeoRenderLayer;
import net.minecraft.client.model.*;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.onixary.shapeShifterCurseFabric.render.form_render.*;
import sscextras.bodymorph.*;
import sscextras.client.TrainerFormLayer;

/** Additive pads on SSC-owned limbs share the fitted animated paw surface used by molds. */
public final class BodyPartFormLayer extends GeoRenderLayer<FormAnimatable> {
    private final ModelPart pads;
    private final IdentityHashMap<GeoBone,TrainerFormLayer.Fit> fits=new IdentityHashMap<>();
    public BodyPartFormLayer(FormRenderer renderer) {
        super(renderer);var data=new ModelData();var root=data.getRoot().addChild("pads",ModelPartBuilder.create(),ModelTransform.NONE);
        PawPadDeformation.addSurface(root,"palm",0,0,0,0,1.1f,2.4f,.09f,2.4f);
        for(int i=0;i<3;i++)PawPadDeformation.addSurface(root,"toe"+i,0,0,-1.05f+i*1.1f,0,-1.425f,.9f,.09f,1.35f);
        pads=TexturedModelData.of(data,1,1).createModel().getChild("pads");
    }
    @Override public void renderForBone(MatrixStack matrices,FormAnimatable form,GeoBone bone,RenderLayer layer,
            VertexConsumerProvider buffers,VertexConsumer vertices,float delta,int light,int overlay) {
        if(form.e==null||form.e.isInvisible()||form.e.isSpectator()||bone.isHidden()||light==0x7ffffffe)return;
        int index=switch(bone.getName()){case "bipedLeftArm"->0;case "bipedRightArm"->1;case "bipedLeftLeg"->2;case "bipedRightLeg"->3;default->-1;};
        if(index<0||!NativeBodySurfaces.ownsLimb(form.e,BodyParts.PAWS.get(index)))return;
        var fit=fits.computeIfAbsent(bone,value->TrainerFormLayer.fit(value,false));if(fit==null)return;
        var view=BodyAnatomy.part(form.e,BodyParts.PADS.get(index));
        if(!view.present()||view.inherited()||!view.shape().equals(PawPads.SHAPE))return;
        var appearance=BodyPartMaterials.appearance(form.e,view.definition().id());
        var texture=BodyPartMaterials.texture(BodyPartMaterials.PLAIN,appearance);
        if(sscextras.petrification.Petrification.poseLocked(form.e)){texture=sscextras.client.PetrificationClient.texture(texture);appearance=BodyMorphState.Appearance.NATURAL;}
        for(var name:PawPadDeformation.SURFACES)PawPadDeformation.configureSurface(pads.getChild(name),1,1,1,view.growth());
        float tint=PawPadDeformation.tint(view.growth());
        matrices.push();matrices.translate(fit.x(),fit.y(),fit.z());matrices.scale(fit.width(),-1,fit.depth());
        pads.render(matrices,buffers.getBuffer(BodyPartMaterials.layer(texture,1)),light,overlay,
                BodyPartMaterials.channel(appearance,16)*tint,BodyPartMaterials.channel(appearance,8)*tint,BodyPartMaterials.channel(appearance,0)*tint,1);
        matrices.pop();buffers.getBuffer(layer);
    }
}
