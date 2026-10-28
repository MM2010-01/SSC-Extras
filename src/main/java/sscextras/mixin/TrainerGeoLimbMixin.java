package sscextras.mixin;

import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.cache.object.GeoBone;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.onixary.shapeShifterCurseFabric.render.form_render.FormAnimatable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.client.TrainerLimbModel;

/** Only the reshaped limb branch is now owned by the actual player limb joints. */
@Mixin(value = GeoObjectRenderer.class, remap = false)
public abstract class TrainerGeoLimbMixin {
    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method="renderRecursively")
    private void partMaterials(MatrixStack matrices,GeoAnimatable animatable,GeoBone bone,RenderLayer layer,
            VertexConsumerProvider buffers,VertexConsumer vertices,boolean again,float delta,int light,int overlay,
            float red,float green,float blue,float alpha,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        var before=sscextras.client.bodymorph.BodyPartMaterials.context();
        if(animatable instanceof FormAnimatable form&&form.e!=null)sscextras.client.bodymorph.BodyPartMaterials.enter(form.e,buffers,layer);
        try{original.call(matrices,animatable,bone,layer,buffers,vertices,again,delta,light,overlay,red,green,blue,alpha);}
        finally{sscextras.client.bodymorph.BodyPartMaterials.restore(before);}
    }
    @Inject(method = "renderRecursively", at = @At("HEAD"), cancellable = true)
    private void trainerLimb(MatrixStack matrices, GeoAnimatable animatable, GeoBone bone, RenderLayer layer,
            VertexConsumerProvider buffers, VertexConsumer vertices, boolean again, float delta, int light, int overlay,
            float red, float green, float blue, float alpha, CallbackInfo ci) {
        if (!(animatable instanceof FormAnimatable form) || form.e == null) return;
        String name = bone.getName();
        if ((name.equals("bipedLeftArm") || name.equals("bipedRightArm")) && TrainerLimbModel.active(form.e, true)
                || (name.equals("bipedLeftLeg") || name.equals("bipedRightLeg")) && TrainerLimbModel.active(form.e, false)) ci.cancel();
    }
}
