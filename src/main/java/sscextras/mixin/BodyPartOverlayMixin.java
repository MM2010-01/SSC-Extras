package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.onixary.shapeShifterCurseFabric.render.form_render.FormRenderFeature;
import org.spongepowered.asm.mixin.Mixin;
import sscextras.client.bodymorph.BodyPartMaterials;

/** SSC replays vanilla parts for its skin overlays; applied surface materials are already drawn. */
@Mixin(value=FormRenderFeature.class,remap=false)
public abstract class BodyPartOverlayMixin {
    @WrapMethod(method="rM_PartB")
    private static void bodyOverlay(PlayerEntityRenderer renderer,AbstractClientPlayerEntity player,float yaw,float delta,
            MatrixStack matrices,VertexConsumerProvider buffers,int light,Operation<Void> original) {
        var before=BodyPartMaterials.enterOverlay(player,buffers);
        try{original.call(renderer,player,yaw,delta,matrices,buffers,light);}
        finally{BodyPartMaterials.restore(before);}
    }
    @WrapMethod(method="rFPM_PartB")
    private static void handOverlay(PlayerEntityRenderer renderer,MatrixStack matrices,VertexConsumerProvider buffers,int light,
            AbstractClientPlayerEntity player,ModelPart arm,ModelPart sleeve,Operation<Void> original) {
        var before=BodyPartMaterials.enterOverlay(player,buffers);
        try{original.call(renderer,matrices,buffers,light,player,arm,sleeve);}
        finally{BodyPartMaterials.restore(before);}
    }
}
